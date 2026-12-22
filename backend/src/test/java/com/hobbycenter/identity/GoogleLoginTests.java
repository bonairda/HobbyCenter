package com.hobbycenter.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import jakarta.servlet.http.Cookie;

/**
 * Fase 9: login con Google (OIDC + PKCE) contra un proveedor falso. Alta nueva, entrar en
 * una cuenta existente por email verificado, cuenta sin verificar (se le quita la
 * contraseña), vinculación desde una sesión, desvinculación y errores.
 */
@IntegrationTest
class GoogleLoginTests {

	static HttpServer provider;

	static RSAKey signingKey;

	/** Claims del próximo ID token que emitirá el proveedor falso. */
	static final AtomicReference<Map<String, Object>> nextClaims = new AtomicReference<>();

	/** code_challenge recibido en la autorización, para comprobar PKCE en el canje. */
	static final AtomicReference<String> challenge = new AtomicReference<>();

	/** {@code state} del último intento, como lo ve la app en la dirección de vuelta. */
	static final AtomicReference<String> lastState = new AtomicReference<>();

	@BeforeAll
	static void startProvider() throws Exception {
		signingKey = new RSAKeyGenerator(2048).keyID("k1").generate();
		provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		provider.createContext("/jwks", ex -> reply(ex, 200, new JWKSet(signingKey.toPublicJWK()).toString()));
		provider.createContext("/token", GoogleLoginTests::token);
		provider.start();
	}

	@AfterAll
	static void stopProvider() {
		provider.stop(0);
	}

	@DynamicPropertySource
	static void googleProperties(DynamicPropertyRegistry registry) {
		registry.add("hobbycenter.oauth.google.client-id", () -> "test-client");
		registry.add("hobbycenter.oauth.google.client-secret", () -> "test-secret");
		registry.add("hobbycenter.oauth.google.authorization-uri", () -> base() + "/authorize");
		registry.add("hobbycenter.oauth.google.token-uri", () -> base() + "/token");
		registry.add("hobbycenter.oauth.google.jwk-set-uri", () -> base() + "/jwks");
		registry.add("hobbycenter.oauth.google.issuer", () -> "https://issuer.test");
	}

	static String base() {
		return "http://127.0.0.1:" + provider.getAddress().getPort();
	}

	static void token(HttpExchange ex) throws IOException {
		Map<String, String> form = parse(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
		try {
			String expected = Base64.getUrlEncoder()
				.withoutPadding()
				.encodeToString(MessageDigest.getInstance("SHA-256")
					.digest(form.get("code_verifier").getBytes(StandardCharsets.US_ASCII)));
			if (!"test-secret".equals(form.get("client_secret")) || !expected.equals(challenge.get())) {
				reply(ex, 400, "{\"error\":\"invalid_grant\"}");
				return;
			}
			JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder().issuer("https://issuer.test")
				.audience("test-client")
				.issueTime(new Date())
				.expirationTime(new Date(System.currentTimeMillis() + 600_000));
			nextClaims.get().forEach(claims::claim);
			SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").build(), claims.build());
			jwt.sign(new RSASSASigner(signingKey));
			reply(ex, 200, "{\"access_token\":\"at\",\"token_type\":\"Bearer\",\"id_token\":\"" + jwt.serialize() + "\"}");
		}
		catch (Exception e) {
			reply(ex, 500, "{}");
		}
	}

	static void reply(HttpExchange ex, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().set("Content-Type", "application/json");
		ex.sendResponseHeaders(status, bytes.length);
		try (OutputStream os = ex.getResponseBody()) {
			os.write(bytes);
		}
	}

	static Map<String, String> parse(String query) {
		Map<String, String> map = new HashMap<>();
		for (String pair : query.split("&")) {
			int eq = pair.indexOf('=');
			if (eq > 0) {
				map.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
						URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
			}
		}
		return map;
	}

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void googleLoginLinkingAndErrors() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		assertThat(mvc.get().uri("/api/v1/auth/providers")).bodyJson().extractingPath("$").asArray().containsExactly("GOOGLE");

		// 1. Alta nueva con Google: cuenta verificada, sin contraseña, vuelve a returnUrl
		String newEmail = AuthTestSupport.uniqueUsername() + "@gmail.test";
		MockHttpServletResponse login = googleFlow("/feed", null,
				Map.of("sub", "g-new", "email", newEmail, "email_verified", true, "name", "Nueva Persona", "locale", "en"));
		assertThat(login.getHeader(HttpHeaders.LOCATION)).isEqualTo("http://localhost:4200/auth/callback?returnUrl=%2Ffeed");
		String access = refresh(login);
		assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.email").isEqualTo(newEmail);
			assertThat(json).extractingPath("$.status").isEqualTo("ACTIVE");
			assertThat(json).extractingPath("$.hasPassword").isEqualTo(false);
			assertThat(json).extractingPath("$.profile.displayName").isEqualTo("Nueva Persona");
			assertThat(json).extractingPath("$.settings.language").isEqualTo("en");
		});
		// Sin contraseña no puede desvincular su único acceso; puede poner una sin la actual
		assertThat(mvc.delete().uri("/api/v1/me/oauth/google").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(mvc.put()
			.uri("/api/v1/me/password")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + access)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"newPassword\":\"una-clave-nueva-123\"}")).hasStatus2xxSuccessful();

		// 2. La misma cuenta de Google vuelve a entrar en la misma cuenta
		MockHttpServletResponse again = googleFlow("/", null, Map.of("sub", "g-new", "email", newEmail, "email_verified", true));
		assertThat(again.getHeader(HttpHeaders.LOCATION)).contains("/auth/callback");

		// 3. Cuenta existente verificada con el mismo email: entra en ella y se vincula
		LoggedIn carol = auth.registerVerifyAndLogin();
		MockHttpServletResponse carolLogin = googleFlow("/", null,
				Map.of("sub", "g-carol", "email", carol.email(), "email_verified", true));
		String carolAccess = refresh(carolLogin);
		assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + carolAccess)).bodyJson()
			.extractingPath("$.username")
			.isEqualTo(carol.username());

		// 4. Cuenta sin verificar con ese email (pudo registrarla otro): se verifica y pierde la contraseña
		String pending = AuthTestSupport.uniqueUsername();
		assertThat(auth.register(pending, pending + "@test.hobbycenter")).hasStatus(HttpStatus.CREATED);
		refresh(googleFlow("/", null, Map.of("sub", "g-pending", "email", pending + "@test.hobbycenter", "email_verified", true)));
		assertThat(auth.login(pending, AuthTestSupport.PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);

		// 5. Email no verificado por Google: no se crea ni se vincula nada
		MockHttpServletResponse unverified = googleFlow("/", null,
				Map.of("sub", "g-x", "email", "x@gmail.test", "email_verified", false));
		assertThat(unverified.getHeader(HttpHeaders.LOCATION)).endsWith("/login?oauthError=oauth-email-unverified");

		// 6. Vincular desde una sesión con contraseña; después se puede desvincular
		LoggedIn dave = auth.registerVerifyAndLogin();
		String linkToken = JsonPath.read(AuthTestSupport.contentOf(mvc.post()
			.uri("/api/v1/me/oauth/google/link-token")
			.header(HttpHeaders.AUTHORIZATION, dave.bearer())
			.exchange()
			.getResponse()), "$.token");
		MockHttpServletResponse linked = googleFlow("/", linkToken,
				Map.of("sub", "g-dave", "email", "otra-direccion@gmail.test", "email_verified", true));
		assertThat(linked.getHeader(HttpHeaders.LOCATION)).endsWith("/settings/account?linked=google");
		assertThat(mvc.get().uri("/api/v1/me/oauth").header(HttpHeaders.AUTHORIZATION, dave.bearer())).bodyJson()
			.extractingPath("$[0].email")
			.isEqualTo("otra-direccion@gmail.test");
		// Esa cuenta de Google ya no puede vincularse a otro usuario
		String carolLink = JsonPath.read(AuthTestSupport.contentOf(mvc.post()
			.uri("/api/v1/me/oauth/google/link-token")
			.header(HttpHeaders.AUTHORIZATION, carol.bearer())
			.exchange()
			.getResponse()), "$.token");
		assertThat(googleFlow("/", carolLink, Map.of("sub", "g-dave", "email", "otra-direccion@gmail.test", "email_verified", true))
			.getHeader(HttpHeaders.LOCATION)).endsWith("/settings/account?oauthError=oauth-linked-elsewhere");
		assertThat(mvc.delete().uri("/api/v1/me/oauth/google").header(HttpHeaders.AUTHORIZATION, dave.bearer()))
			.hasStatus(HttpStatus.NO_CONTENT);

		// 7. Estado manipulado y redirecciones abiertas
		MvcTestResult start = mvc.get().uri("/api/v1/auth/oauth/google/start?returnUrl=//evil.test").exchange();
		Cookie state = start.getResponse().getCookie("hc_oauth");
		assertThat(mvc.get()
			.uri("/api/v1/auth/oauth/google/callback?code=x&state=otro")
			.cookie(state)
			.exchange()
			.getResponse()
			.getHeader(HttpHeaders.LOCATION)).endsWith("/login?oauthError=oauth-invalid-state");
	}

	/** Recorre el flujo: start → (Google) → callback; devuelve la respuesta del callback. */
	private MockHttpServletResponse googleFlow(String returnUrl, String linkToken, Map<String, Object> claims) {
		return googleFlow(returnUrl, linkToken, claims, false);
	}

	private MockHttpServletResponse googleFlow(String returnUrl, String linkToken, Map<String, Object> claims, boolean app) {
		String uri = "/api/v1/auth/oauth/google/start?returnUrl=" + returnUrl + (linkToken == null ? "" : "&link=" + linkToken)
				+ (app ? "&client=app" : "");
		MockHttpServletResponse start = mvc.get().uri(uri).exchange().getResponse();
		assertThat(start.getStatus()).isEqualTo(302);
		Map<String, String> params = parse(URI.create(start.getHeader(HttpHeaders.LOCATION)).getRawQuery());
		assertThat(params).containsEntry("client_id", "test-client").containsEntry("code_challenge_method", "S256");
		challenge.set(params.get("code_challenge"));
		lastState.set(params.get("state"));
		Map<String, Object> withNonce = new HashMap<>(claims);
		withNonce.put("nonce", params.get("nonce"));
		nextClaims.set(withNonce);
		return mvc.get()
			.uri("/api/v1/auth/oauth/google/callback?code=abc&state=" + params.get("state"))
			.cookie(start.getCookie("hc_oauth"))
			.exchange()
			.getResponse();
	}

	/** Vincular desde la app también pasa por el navegador del sistema y vuelve a la app (ADR-129). */
	@Test
	void linkingFromTheMobileAppComesBackToTheApp() {
		LoggedIn eva = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String token = JsonPath.read(AuthTestSupport.contentOf(mvc.post()
			.uri("/api/v1/me/oauth/google/link-token")
			.header(HttpHeaders.AUTHORIZATION, eva.bearer())
			.exchange()
			.getResponse()), "$.token");
		Map<String, Object> claims = Map.of("sub", "g-eva", "email", "eva@gmail.test", "email_verified", true);
		assertThat(googleFlow("/", token, claims, true).getHeader(HttpHeaders.LOCATION))
			.endsWith("/auth/app-callback?linked=google");
		LoggedIn otra = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String other = JsonPath.read(AuthTestSupport.contentOf(mvc.post()
			.uri("/api/v1/me/oauth/google/link-token")
			.header(HttpHeaders.AUTHORIZATION, otra.bearer())
			.exchange()
			.getResponse()), "$.token");
		assertThat(googleFlow("/", other, claims, true).getHeader(HttpHeaders.LOCATION))
			.endsWith("/auth/app-callback?linkError=oauth-linked-elsewhere");
	}

	/**
	 * Fase 16: desde la app el login se hace en el navegador del sistema; la vuelta no deja
	 * cookie allí, sino un código de un solo uso que la app canjea por la sesión.
	 */
	@Test
	void googleLoginFromTheMobileApp() {
		String email = AuthTestSupport.uniqueUsername() + "@gmail.test";
		MockHttpServletResponse callback = googleFlow("/marketplace", null,
				Map.of("sub", "g-app-" + email, "email", email, "email_verified", true), true);
		String location = callback.getHeader(HttpHeaders.LOCATION);
		assertThat(location).startsWith("http://localhost:4200/auth/app-callback?code=");
		assertThat(callback.getCookie("hc_refresh")).isNull();
		String code = java.net.URLDecoder.decode(location.substring(location.indexOf("code=") + 5), java.nio.charset.StandardCharsets.UTF_8);

		MockHttpServletResponse exchanged = mvc.post()
			.uri("/api/v1/auth/oauth/app-exchange")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"%s\"}".formatted(code))
			.exchange()
			.getResponse();
		assertThat(exchanged.getStatus()).isEqualTo(200);
		assertThat(AuthTestSupport.contentOf(exchanged)).contains("\"returnUrl\":\"/marketplace\"");
		String access = refresh(exchanged);
		assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access)).bodyJson()
			.extractingPath("$.email")
			.isEqualTo(email);
		// Un solo uso
		assertThat(mvc.post()
			.uri("/api/v1/auth/oauth/app-exchange")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"%s\"}".formatted(code))).hasStatus(HttpStatus.BAD_REQUEST);
	}

	/**
	 * Android abre la app con la dirección de vuelta de Google antes de que el navegador llegue a la
	 * página final (ADR-229): la app pregunta cómo acabó con el {@code state} de esa dirección.
	 */
	@Test
	void theAppCanAskHowTheLoginEnded() {
		String email = AuthTestSupport.uniqueUsername() + "@gmail.test";
		String location = googleFlow("/feed", null, Map.of("sub", "g-ret-" + email, "email", email, "email_verified", true),
				true)
			.getHeader(HttpHeaders.LOCATION);
		String state = lastState.get();
		String asked = appReturn(state);
		assertThat("http://localhost:4200" + JsonPath.read(asked, "$.path")).isEqualTo(location);
		// Una sola vez, y nada de un intento que no existe
		assertThat((Object) JsonPath.read(appReturn(state), "$.path")).isNull();
		assertThat((Object) JsonPath.read(appReturn("otro"), "$.path")).isNull();
		// En la web no hace falta: no se guarda
		googleFlow("/", null, Map.of("sub", "g-ret-" + email, "email", email, "email_verified", true));
		assertThat((Object) JsonPath.read(appReturn(lastState.get()), "$.path")).isNull();
	}

	private String appReturn(String state) {
		return AuthTestSupport.contentOf(mvc.post()
			.uri("/api/v1/auth/app-return")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"state\":\"%s\"}".formatted(state))
			.exchange()
			.getResponse());
	}

	@Test
	void googleLoginErrorsFromTheMobileAppGoBackToTheApp() {
		String email = AuthTestSupport.uniqueUsername() + "@gmail.test";
		MockHttpServletResponse callback = googleFlow("/", null,
				Map.of("sub", "g-app-bad-" + email, "email", email, "email_verified", false), true);
		assertThat(callback.getHeader(HttpHeaders.LOCATION))
			.isEqualTo("http://localhost:4200/auth/app-callback?error=oauth-email-unverified");
	}

	/** Canjea la cookie de refresh del callback por un access token. */
	private String refresh(MockHttpServletResponse callback) {
		Cookie refresh = callback.getCookie("hc_refresh");
		assertThat(refresh).as("refresh cookie").isNotNull();
		return JsonPath.read(AuthTestSupport.contentOf(mvc.post().uri("/api/v1/auth/refresh").cookie(refresh).exchange().getResponse()),
				"$.accessToken");
	}

}
