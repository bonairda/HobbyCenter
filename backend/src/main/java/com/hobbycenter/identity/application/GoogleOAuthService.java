package com.hobbycenter.identity.application;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.SystemSettings;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.identity.config.IdentityProperties;
import com.hobbycenter.identity.config.OAuthProperties;
import com.hobbycenter.identity.domain.Profile;
import com.hobbycenter.identity.domain.ProfileRepository;
import com.hobbycenter.identity.domain.Role;
import com.hobbycenter.identity.domain.RoleRepository;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.domain.UserRepository;
import com.hobbycenter.identity.domain.UserSettings;
import com.hobbycenter.identity.domain.UserSettingsRepository;
import com.hobbycenter.identity.domain.UserStatus;
import com.hobbycenter.identity.events.IdentityEvents.UserEmailVerified;
import com.hobbycenter.identity.events.IdentityEvents.UserLoggedIn;
import com.hobbycenter.identity.events.IdentityEvents.UserRegistered;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.ClientInfo;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Login y vinculación con Google (OpenID Connect, flujo de código con PKCE en el
 * backend, ADR-046). El estado viaja en una cookie firmada (HMAC con el secreto JWT) que
 * caduca en 10 minutos; el ID token se valida con las claves públicas de Google
 * (firma, emisor, audiencia, caducidad y {@code nonce}).
 *
 * <p>Al entrar con Google: si la cuenta Google ya está vinculada, se entra con ella; si
 * no, y Google confirma el email, se vincula a la cuenta con ese email (si estaba sin
 * verificar se verifica y se le quita la contraseña, para que nadie que la registrase
 * antes con ese email conserve el acceso); si no existe, se crea una cuenta nueva.
 */
@Service
public class GoogleOAuthService {

	public static final String PROVIDER = "GOOGLE";

	private static final Duration STATE_TTL = Duration.ofMinutes(10);

	private static final Duration LINK_TTL = Duration.ofMinutes(5);

	private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

	private final OAuthProperties.Google google;

	private final IdentityProperties identity;

	private final UserRepository users;

	private final ProfileRepository profiles;

	private final UserSettingsRepository settings;

	private final RoleRepository roles;

	private final EntitlementService entitlements;

	private final SystemSettings systemSettings;

	private final AdminBootstrap adminBootstrap;

	private final RefreshTokenService refreshTokens;

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final SecureRandom random = new SecureRandom();

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	private volatile NimbusJwtDecoder decoder;

	private final AppLoginCodes appCodes;

	private final MfaService mfa;

	private final AuthService auth;

	GoogleOAuthService(OAuthProperties oauth, IdentityProperties identity, UserRepository users,
			ProfileRepository profiles, UserSettingsRepository settings, RoleRepository roles,
			EntitlementService entitlements, SystemSettings systemSettings, AdminBootstrap adminBootstrap,
			RefreshTokenService refreshTokens, JdbcClient jdbc, JsonMapper json, ApplicationEventPublisher events,
			Clock clock, AppLoginCodes appCodes, MfaService mfa, AuthService auth) {
		this.appCodes = appCodes;
		this.mfa = mfa;
		this.auth = auth;
		this.google = oauth.google();
		this.identity = identity;
		this.users = users;
		this.profiles = profiles;
		this.settings = settings;
		this.roles = roles;
		this.entitlements = entitlements;
		this.systemSettings = systemSettings;
		this.adminBootstrap = adminBootstrap;
		this.refreshTokens = refreshTokens;
		this.jdbc = jdbc;
		this.json = json;
		this.events = events;
		this.clock = clock;
	}

	public boolean enabled() {
		return google.configured();
	}

	/** Inicio del flujo: URL de Google y valor de la cookie de estado. */
	public record Start(String authorizationUrl, String stateCookie) {
	}

	/**
	 * Resultado: sesión nueva (login) o cuenta vinculada (link); returnUrl relativo. Desde la
	 * app móvil ({@code appCode} no nulo) no hay refresh token: la app canjea el código.
	 */
	public record Outcome(UUID userId, String refreshToken, boolean linked, String returnUrl, String appCode,
			String mfaToken, boolean app) {

		public Outcome(UUID userId, String refreshToken, boolean linked, String returnUrl) {
			this(userId, refreshToken, linked, returnUrl, null, null, false);
		}

		/** Falta el segundo paso (ADR-093): la web lo pide con este token. */
		public boolean mfaRequired() {
			return mfaToken != null;
		}

	}

	/** Error del flujo que se muestra en la web ({@code code} va a la URL). */
	public static class OAuthFlowException extends RuntimeException {

		private final String code;

		private final boolean link;

		private final boolean app;

		OAuthFlowException(String code, boolean link) {
			this(code, link, false);
		}

		private OAuthFlowException(String code, boolean link, boolean app) {
			super(code);
			this.code = code;
			this.link = link;
			this.app = app;
		}

		/** El login o la vinculación empezó en la app móvil: el error se devuelve a la app (ADR-058). */
		public boolean app() {
			return app;
		}

		public String code() {
			return code;
		}

		public boolean link() {
			return link;
		}

	}

	// --- Inicio ------------------------------------------------------------------------------

	/**
	 * @param returnUrl ruta relativa de la web a la que volver
	 * @param linkToken token de {@link #linkToken(UUID)} para vincular en vez de entrar
	 */
	public Start start(String returnUrl, String linkToken) {
		return start(returnUrl, linkToken, false);
	}

	/** @param app el flujo empezó en la app móvil (vuelve con un código de un solo uso) */
	public Start start(String returnUrl, String linkToken, boolean app) {
		requireEnabled();
		UUID linkUser = linkToken == null || linkToken.isBlank() ? null : verifyLinkToken(linkToken);
		String state = randomToken();
		String nonce = randomToken();
		String verifier = randomToken() + randomToken();
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("state", state);
		data.put("nonce", nonce);
		data.put("verifier", verifier);
		data.put("returnUrl", safeReturnUrl(returnUrl));
		data.put("link", linkUser == null ? null : linkUser.toString());
		data.put("app", app);
		data.put("exp", clock.instant().plus(STATE_TTL).getEpochSecond());
		String url = google.authorizationUri() + "?response_type=code&scope=" + enc("openid email profile")
				+ "&client_id=" + enc(google.clientId()) + "&redirect_uri=" + enc(redirectUri()) + "&state=" + enc(state)
				+ "&nonce=" + enc(nonce) + "&code_challenge=" + enc(challenge(verifier))
				+ "&code_challenge_method=S256&prompt=select_account";
		return new Start(url, sign(json.writeValueAsString(data)));
	}

	/** Token de corta duración que autoriza a vincular Google a la cuenta {@code userId}. */
	public String linkToken(UUID userId) {
		requireEnabled();
		return sign(json.writeValueAsString(
				Map.of("linkUser", userId.toString(), "exp", clock.instant().plus(LINK_TTL).getEpochSecond())));
	}

	// --- Vuelta de Google -------------------------------------------------------------------

	@Transactional
	public Outcome callback(String code, String state, String error, String stateCookie, ClientInfo client) {
		JsonNode data = stateCookie == null ? null : verify(stateCookie);
		try {
			return callback(code, state, error, data, client);
		}
		catch (OAuthFlowException ex) {
			if (data != null && data.path("app").asBoolean(false)) {
				throw new OAuthFlowException(ex.code(), ex.link(), true);
			}
			throw ex;
		}
	}

	private Outcome callback(String code, String state, String error, JsonNode data, ClientInfo client) {
		boolean link = data != null && data.hasNonNull("link");
		if (data == null || !text(data, "state").equals(state)) {
			throw new OAuthFlowException("oauth-invalid-state", link);
		}
		if (error != null || code == null) {
			throw new OAuthFlowException("oauth-cancelled", link);
		}
		Jwt idToken = exchange(code, text(data, "verifier"), text(data, "nonce"), link);
		String sub = idToken.getSubject();
		String email = idToken.getClaimAsString("email");
		boolean emailVerified = Boolean.TRUE.equals(idToken.getClaimAsBoolean("email_verified"));
		String returnUrl = text(data, "returnUrl");
		Instant now = clock.instant();
		Optional<UUID> linkedUser = jdbc.sql("SELECT user_id FROM oauth_accounts WHERE provider = :p AND provider_user_id = :s")
			.param("p", PROVIDER)
			.param("s", sub)
			.query(UUID.class)
			.optional();

		if (link) {
			UUID userId = UUID.fromString(text(data, "link"));
			if (linkedUser.isPresent() && !linkedUser.get().equals(userId)) {
				throw new OAuthFlowException("oauth-linked-elsewhere", true);
			}
			if (linkedUser.isEmpty()) {
				insertAccount(userId, sub, email, now);
			}
			return new Outcome(userId, null, true, returnUrl, null, null, data.path("app").asBoolean(false));
		}

		User user;
		if (linkedUser.isPresent()) {
			user = users.findById(linkedUser.get()).orElseThrow(() -> new OAuthFlowException("oauth-failed", false));
		}
		else {
			if (email == null || !emailVerified) {
				throw new OAuthFlowException("oauth-email-unverified", false);
			}
			Optional<User> byEmail = users.findActiveByEmail(User.normalizeEmail(email));
			user = byEmail.orElseGet(() -> register(idToken, email, client));
			if (user.getStatus() == UserStatus.PENDING_VERIFICATION) {
				// Google confirma el email: se verifica y se quita una contraseña que pudo poner otro
				user.clearPassword();
				user.verifyEmail(now);
				adminBootstrap.applyTo(user);
				events.publishEvent(new UserEmailVerified(user.getId()));
			}
			insertAccount(user.getId(), sub, email, now);
		}
		if (user.getDeletedAt() != null || !user.canAuthenticate()) {
			throw new OAuthFlowException("account-suspended", false);
		}
		jdbc.sql("UPDATE oauth_accounts SET last_login_at = :now WHERE provider = :p AND provider_user_id = :s")
			.param("now", java.sql.Timestamp.from(now))
			.param("p", PROVIDER)
			.param("s", sub)
			.update();
		boolean app = data.path("app").asBoolean(false);
		if (mfa.enabled(user.getId())) {
			// Segundo paso: en la web o, desde la app, en su propia pantalla de login
			return new Outcome(user.getId(), null, false, returnUrl, null, mfa.challenge(user.getId(), returnUrl, app),
					app);
		}
		if (app) {
			// La sesión se crea al canjear el código en la app (la cookie es del WebView, no del navegador)
			users.recordLogin(user.getId(), now);
			events.publishEvent(new UserLoggedIn(user.getId(), client.ip(), client.userAgent()));
			return new Outcome(user.getId(), null, false, returnUrl, appCodes.issue(user.getId(), returnUrl), null, true);
		}
		return new Outcome(user.getId(), auth.openSession(user, client, false).refreshToken(), false, returnUrl);
	}

	// --- Vinculaciones ---------------------------------------------------------------------

	public record LinkedAccount(String provider, String email, Instant createdAt, Instant lastLoginAt) {
	}

	public List<LinkedAccount> linkedAccounts(UUID userId) {
		return jdbc.sql("SELECT provider, email, created_at, last_login_at FROM oauth_accounts WHERE user_id = :u ORDER BY provider")
			.param("u", userId)
			.query((rs, n) -> new LinkedAccount(rs.getString("provider"), rs.getString("email"),
					rs.getTimestamp("created_at").toInstant(),
					rs.getTimestamp("last_login_at") == null ? null : rs.getTimestamp("last_login_at").toInstant()))
			.list();
	}

	/** Desvincula; no se permite si es la única forma de entrar (cuenta sin contraseña). */
	@Transactional
	public void unlink(UUID userId, String provider) {
		User user = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
		long others = jdbc.sql("SELECT count(*) FROM oauth_accounts WHERE user_id = :u AND provider <> :p")
			.param("u", userId)
			.param("p", provider)
			.query(Long.class)
			.single();
		if (user.getPasswordHash() == null && others == 0) {
			throw ApiException.unprocessable("last-login-method", "Set a password before unlinking your only sign-in method");
		}
		int removed = jdbc.sql("DELETE FROM oauth_accounts WHERE user_id = :u AND provider = :p")
			.param("u", userId)
			.param("p", provider)
			.update();
		if (removed == 0) {
			throw ApiException.notFound("Linked account");
		}
	}

	/** Borra las vinculaciones de una cuenta anonimizada (en la misma transacción). */
	@org.springframework.context.event.EventListener
	public void on(com.hobbycenter.identity.events.IdentityEvents.UserAnonymized e) {
		jdbc.sql("DELETE FROM oauth_accounts WHERE user_id = :u").param("u", e.userId()).update();
	}

	// --- Internos -------------------------------------------------------------------------------

	private User register(Jwt idToken, String email, ClientInfo client) {
		if (!systemSettings.getBoolean(SystemSettings.REGISTRATION_OPEN, true)) {
			throw new OAuthFlowException("registration-closed", false);
		}
		String username = uniqueUsername(email);
		User user = new User(User.normalizeEmail(email), username, null);
		user.getRoles().add(roles.findByCode(Role.USER).orElseThrow());
		user.verifyEmail(clock.instant());
		user = users.saveAndFlush(user);
		String name = idToken.getClaimAsString("name");
		Profile profile = new Profile(user.getId(), name == null || name.isBlank() ? username
				: name.length() > 60 ? name.substring(0, 60) : name);
		profiles.saveAndFlush(profile);
		String locale = idToken.getClaimAsString("locale");
		String language = locale != null && locale.toLowerCase(Locale.ROOT).startsWith("en") ? "en" : "es";
		settings.save(new UserSettings(user.getId(), language, "Europe/Madrid"));
		entitlements.assignDefaultPlan(user.getId());
		adminBootstrap.applyTo(user);
		events.publishEvent(new UserRegistered(user.getId(), username, language, client.ip(), client.userAgent()));
		events.publishEvent(new UserEmailVerified(user.getId()));
		return user;
	}

	/** Nombre de usuario a partir del email: caracteres válidos, 3-30, con sufijo si está cogido. */
	private String uniqueUsername(String email) {
		String base = email.substring(0, email.indexOf('@')).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.]", "");
		if (base.length() < 3) {
			base = (base + "user").substring(0, Math.max(3, base.length()));
		}
		if (base.length() > 24) {
			base = base.substring(0, 24);
		}
		String candidate = base;
		for (int i = 2; users.usernameTaken(candidate); i++) {
			candidate = base + i;
		}
		return candidate;
	}

	private void insertAccount(UUID userId, String sub, String email, Instant now) {
		try {
			jdbc.sql("""
					INSERT INTO oauth_accounts (id, user_id, provider, provider_user_id, email, created_at)
					VALUES (:id, :u, :p, :s, :e, :now)
					""")
				.param("id", Ids.newId())
				.param("u", userId)
				.param("p", PROVIDER)
				.param("s", sub)
				.param("e", email)
				.param("now", java.sql.Timestamp.from(now))
				.update();
		}
		catch (org.springframework.dao.DuplicateKeyException ex) {
			// La cuenta ya tiene otra cuenta de Google vinculada
			throw new OAuthFlowException("oauth-already-linked", true);
		}
	}

	/** Canjea el código por tokens y valida el ID token. */
	private Jwt exchange(String code, String verifier, String nonce, boolean link) {
		String form = "grant_type=authorization_code&code=" + enc(code) + "&redirect_uri=" + enc(redirectUri())
				+ "&client_id=" + enc(google.clientId()) + "&client_secret=" + enc(google.clientSecret())
				+ "&code_verifier=" + enc(verifier);
		HttpRequest request = HttpRequest.newBuilder(URI.create(google.tokenUri()))
			.timeout(Duration.ofSeconds(15))
			.header("Content-Type", "application/x-www-form-urlencoded")
			.header("Accept", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(form))
			.build();
		try {
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				throw new OAuthFlowException("oauth-failed", link);
			}
			String idToken = text(json.readTree(response.body()), "id_token");
			Jwt jwt = decoder().decode(idToken);
			String issuer = jwt.getClaimAsString("iss");
			boolean issuerOk = google.issuer().equals(issuer)
					|| (google.issuer().equals("https://accounts.google.com") && "accounts.google.com".equals(issuer));
			if (!issuerOk || jwt.getAudience() == null || !jwt.getAudience().contains(google.clientId())
					|| !nonce.equals(jwt.getClaimAsString("nonce"))) {
				throw new OAuthFlowException("oauth-failed", link);
			}
			return jwt;
		}
		catch (IOException | JwtException ex) {
			throw new OAuthFlowException("oauth-failed", link);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new OAuthFlowException("oauth-failed", link);
		}
	}

	private NimbusJwtDecoder decoder() {
		if (decoder == null) {
			decoder = NimbusJwtDecoder.withJwkSetUri(google.jwkSetUri()).build();
		}
		return decoder;
	}

	private String redirectUri() {
		return google.redirectUri() != null && !google.redirectUri().isBlank() ? google.redirectUri()
				: identity.frontendUrl() + "/api/v1/auth/oauth/google/callback";
	}

	private void requireEnabled() {
		if (!enabled()) {
			throw ApiException.notFound("OAuth provider");
		}
	}

	private UUID verifyLinkToken(String token) {
		JsonNode data = verify(token);
		if (data == null || !data.hasNonNull("linkUser")) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "invalid-token", "Invalid or expired link token");
		}
		return UUID.fromString(text(data, "linkUser"));
	}

	/** Valor firmado: base64url(json) + "." + base64url(HMAC-SHA256). */
	private String sign(String payload) {
		String body = B64.encodeToString(payload.getBytes(StandardCharsets.UTF_8));
		return body + "." + B64.encodeToString(hmac(body));
	}

	/** Comprueba firma y caducidad; null si no es válido. */
	private JsonNode verify(String signed) {
		int dot = signed.indexOf('.');
		if (dot <= 0) {
			return null;
		}
		String body = signed.substring(0, dot);
		byte[] expected = hmac(body);
		byte[] given;
		try {
			given = Base64.getUrlDecoder().decode(signed.substring(dot + 1));
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
		if (!MessageDigest.isEqual(expected, given)) {
			return null;
		}
		JsonNode data = json.readTree(new String(Base64.getUrlDecoder().decode(body), StandardCharsets.UTF_8));
		return data.path("exp").asLong(0) < clock.instant().getEpochSecond() ? null : data;
	}

	private byte[] hmac(String value) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(("oauth:" + identity.jwtSecret()).getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static String challenge(String verifier) {
		try {
			return B64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
		}
		catch (GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** Solo rutas internas de la web (evita redirecciones abiertas). */
	static String safeReturnUrl(String url) {
		return url != null && url.startsWith("/") && !url.startsWith("//") && !url.contains("\\") && url.length() < 500
				? url : "/";
	}

	private String randomToken() {
		byte[] bytes = new byte[24];
		random.nextBytes(bytes);
		return B64.encodeToString(bytes);
	}

	private static String enc(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	private static String text(JsonNode node, String field) {
		JsonNode v = node.path(field);
		return v.isMissingNode() || v.isNull() ? "" : v.asString();
	}

}
