package com.hobbycenter.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.SystemSettings;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.identity.config.IdentityProperties;
import com.hobbycenter.identity.domain.EmailToken;
import com.hobbycenter.identity.domain.EmailTokenRepository;
import com.hobbycenter.identity.domain.Profile;
import com.hobbycenter.identity.domain.ProfileRepository;
import com.hobbycenter.identity.domain.Role;
import com.hobbycenter.identity.domain.RoleRepository;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.domain.UserRepository;
import com.hobbycenter.identity.domain.UserSettings;
import com.hobbycenter.identity.domain.UserSettingsRepository;
import com.hobbycenter.identity.domain.UserStatus;
import com.hobbycenter.identity.events.IdentityEvents.LoginFailed;
import com.hobbycenter.identity.events.IdentityEvents.PasswordChanged;
import com.hobbycenter.identity.events.IdentityEvents.UserEmailVerified;
import com.hobbycenter.identity.events.IdentityEvents.UserLoggedIn;
import com.hobbycenter.identity.events.IdentityEvents.UserRegistered;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.ClientInfo;

/**
 * Casos de uso de autenticación (Documentacion/05-api-rest.md#identity).
 */
@Service
public class AuthService {

	public static final String DEFAULT_TIMEZONE = "Europe/Madrid";

	/** Sesión abierta: refresh token (va a la cookie), su familia y si pasó el segundo paso. */
	public record Session(UUID userId, String refreshToken, UUID familyId, boolean mfa) {
	}

	/** Resultado del inicio de sesión: la sesión, o el reto del segundo paso ({@code mfaToken}). */
	public record LoginResult(Session session, String mfaToken) {
	}

	private final UserRepository users;

	private final ProfileRepository profiles;

	private final UserSettingsRepository settings;

	private final RoleRepository roles;

	private final EmailTokenRepository emailTokens;

	private final RefreshTokenService refreshTokens;

	private final PasswordEncoder passwordEncoder;

	private final EntitlementService entitlements;

	private final IdentityMails mails;

	private final SystemSettings systemSettings;

	private final AdminBootstrap adminBootstrap;

	private final IdentityProperties props;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final MfaService mfa;

	private final AccountSecurityService security;

	/** Contraseña de nadie, para comparar cuando la cuenta no existe. */
	private final String noOne;

	AuthService(MfaService mfa, AccountSecurityService security, UserRepository users, ProfileRepository profiles, UserSettingsRepository settings, RoleRepository roles,
			EmailTokenRepository emailTokens, RefreshTokenService refreshTokens, PasswordEncoder passwordEncoder,
			EntitlementService entitlements, IdentityMails mails, SystemSettings systemSettings,
			AdminBootstrap adminBootstrap,
			IdentityProperties props, ApplicationEventPublisher events, Clock clock) {
		this.users = users;
		this.profiles = profiles;
		this.settings = settings;
		this.roles = roles;
		this.emailTokens = emailTokens;
		this.refreshTokens = refreshTokens;
		this.passwordEncoder = passwordEncoder;
		this.noOne = passwordEncoder.encode(TokenHasher.newToken());
		this.entitlements = entitlements;
		this.mails = mails;
		this.systemSettings = systemSettings;
		this.adminBootstrap = adminBootstrap;
		this.props = props;
		this.events = events;
		this.clock = clock;
		this.mfa = mfa;
		this.security = security;
	}

	@Transactional
	public User register(String email, String username, String password, String language, String returnUrl,
			ClientInfo client) {
		if (!systemSettings.getBoolean(SystemSettings.REGISTRATION_OPEN, true)) {
			throw ApiException.forbidden("registration-closed", "Registration is temporarily closed");
		}
		String normalizedEmail = User.normalizeEmail(email);
		String normalizedUsername = User.normalizeUsername(username);
		if (users.emailTaken(normalizedEmail)) {
			throw ApiException.conflict("email-taken", "Email already registered");
		}
		if (users.usernameTaken(normalizedUsername)) {
			throw ApiException.conflict("username-taken", "Username already taken");
		}
		User user = new User(normalizedEmail, normalizedUsername, passwordEncoder.encode(password));
		user.getRoles().add(roles.findByCode(Role.USER).orElseThrow());
		user = users.save(user);
		profiles.save(new Profile(user.getId(), normalizedUsername));
		settings.save(new UserSettings(user.getId(), language, DEFAULT_TIMEZONE));
		entitlements.assignDefaultPlan(user.getId());
		sendVerification(user, language, returnUrl);
		events.publishEvent(new UserRegistered(user.getId(), user.getUsername(), language, client.ip(),
				client.userAgent()));
		return user;
	}

	@Transactional
	public void verifyEmail(String token) {
		EmailToken emailToken = consume(token, EmailToken.Type.VERIFY_EMAIL);
		User user = users.findById(emailToken.getUserId()).orElseThrow(AuthService::invalidToken);
		if (user.getStatus() == UserStatus.PENDING_VERIFICATION || user.getEmailVerifiedAt() == null) {
			user.verifyEmail(clock.instant());
			adminBootstrap.applyTo(user);
			events.publishEvent(new UserEmailVerified(user.getId()));
		}
	}

	/** Reenvía la verificación. No revela si el email existe. */
	@Transactional
	public void resendVerification(String email, String returnUrl) {
		users.findActiveByEmail(User.normalizeEmail(email))
			.filter(u -> u.getStatus() == UserStatus.PENDING_VERIFICATION)
			.ifPresent(u -> sendVerification(u, languageOf(u.getId()), returnUrl));
	}

	/**
	 * Login con email o username. Solo cuentas ACTIVE (email verificado y no
	 * suspendidas). Los errores no distinguen usuario inexistente de contraseña
	 * incorrecta.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public LoginResult login(String identifier, String password, ClientInfo client) {
		String id = identifier.trim().toLowerCase(java.util.Locale.ROOT);
		Optional<User> found = id.contains("@") ? users.findActiveByEmail(id) : users.findActiveByUsername(id);
		if (found.filter(u -> u.getPasswordHash() != null).isEmpty()) {
			// Se tarda lo mismo que con una cuenta que existe: el tiempo tampoco dice si la hay (ADR-207)
			passwordEncoder.matches(password, noOne);
		}
		User user = found.filter(u -> u.getPasswordHash() != null)
			.filter(u -> passwordEncoder.matches(password, u.getPasswordHash()))
			.orElseThrow(() -> {
				events.publishEvent(new LoginFailed(id, "invalid-credentials", client.ip(), client.userAgent()));
				return new ApiException(HttpStatus.UNAUTHORIZED, "invalid-credentials", "Invalid credentials");
			});
		if (user.getStatus() == UserStatus.PENDING_VERIFICATION) {
			events.publishEvent(new LoginFailed(id, "email-not-verified", client.ip(), client.userAgent()));
			throw ApiException.forbidden("email-not-verified", "Confirm your email before signing in");
		}
		if (!user.canAuthenticate()) {
			events.publishEvent(new LoginFailed(id, "account-suspended", client.ip(), client.userAgent()));
			throw ApiException.forbidden("account-suspended", "This account is not active");
		}
		if (mfa.enabled(user.getId())) {
			return new LoginResult(null, mfa.challenge(user.getId(), null, false));
		}
		return new LoginResult(openSession(user, client, false), null);
	}

	/** Segundo paso del inicio de sesión: un código de la app o de recuperación. */
	@Transactional(noRollbackFor = ApiException.class)
	public Session passMfa(String token, String code, ClientInfo client) {
		MfaService.Passed passed = mfa.pass(token, code, client);
		return openSession(currentUser(passed.userId()), client, true);
	}

	/** Segundo paso en un dispositivo recordado: sin código (ADR-258). */
	@Transactional(noRollbackFor = ApiException.class)
	public Session passTrusted(String token, String trustToken, ClientInfo client) {
		return openSession(currentUser(mfa.passTrusted(token, trustToken).userId()), client, true);
	}

	/** Abre la sesión de quien ya se identificó (contraseña, Google y, si la tiene, el segundo paso). */
	public Session openSession(User user, ClientInfo client, boolean mfaPassed) {
		users.recordLogin(user.getId(), clock.instant());
		RefreshTokenService.Opened opened = refreshTokens.open(user.getId(), client, mfaPassed);
		events.publishEvent(new UserLoggedIn(user.getId(), client.ip(), client.userAgent()));
		security.signedIn(user, client);
		return new Session(user.getId(), opened.token(), opened.familyId(), mfaPassed);
	}

	/** Rota el refresh token. Falla si la cuenta ya no está activa. */
	@Transactional(noRollbackFor = ApiException.class)
	public Session refresh(String refreshToken, ClientInfo client) {
		RefreshTokenService.Rotation rotation = refreshTokens.rotate(refreshToken, client);
		User user = users.findById(rotation.userId()).orElseThrow(RefreshTokenService::invalid);
		if (!user.canAuthenticate()) {
			refreshTokens.revokeAll(user.getId());
			throw RefreshTokenService.invalid();
		}
		return new Session(user.getId(), rotation.newToken(), rotation.familyId(), rotation.mfa());
	}

	@Transactional
	public void logout(String refreshToken) {
		if (refreshToken != null) {
			refreshTokens.revokeSession(refreshToken);
		}
	}

	/** Siempre responde igual, exista o no el email (evita enumeración). */
	@Transactional
	public void forgotPassword(String email, String returnUrl) {
		users.findActiveByEmail(User.normalizeEmail(email)).filter(User::canAuthenticate).ifPresent(user -> {
			Instant now = clock.instant();
			emailTokens.invalidateAll(user.getId(), EmailToken.Type.RESET_PASSWORD, now);
			String raw = TokenHasher.newToken();
			emailTokens.save(new EmailToken(user.getId(), EmailToken.Type.RESET_PASSWORD, TokenHasher.hash(raw),
					now.plus(props.resetPasswordTtl()), now));
			mails.sendPasswordReset(user.getEmail(), user.getUsername(), languageOf(user.getId()), raw, returnUrl);
		});
	}

	@Transactional
	public void resetPassword(String token, String newPassword, ClientInfo client) {
		EmailToken emailToken = consume(token, EmailToken.Type.RESET_PASSWORD);
		User user = users.findById(emailToken.getUserId()).filter(User::canAuthenticate)
			.orElseThrow(AuthService::invalidToken);
		user.changePassword(passwordEncoder.encode(newPassword));
		refreshTokens.revokeAll(user.getId());
		events.publishEvent(new PasswordChanged(user.getId(), true, client.ip(), client.userAgent()));
	}

	public User currentUser(UUID userId) {
		return users.findById(userId).filter(User::canAuthenticate)
			.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Account not active"));
	}

	private void sendVerification(User user, String language, String returnUrl) {
		Instant now = clock.instant();
		emailTokens.invalidateAll(user.getId(), EmailToken.Type.VERIFY_EMAIL, now);
		String raw = TokenHasher.newToken();
		emailTokens.save(new EmailToken(user.getId(), EmailToken.Type.VERIFY_EMAIL, TokenHasher.hash(raw),
				now.plus(props.verifyEmailTtl()), now));
		mails.sendVerification(user.getEmail(), user.getUsername(), language, raw, returnUrl);
	}

	private EmailToken consume(String raw, EmailToken.Type type) {
		Instant now = clock.instant();
		EmailToken token = emailTokens.findByTokenHashAndType(TokenHasher.hash(raw), type)
			.filter(t -> t.isUsable(now))
			.orElseThrow(AuthService::invalidToken);
		token.markUsed(now);
		return token;
	}

	private String languageOf(UUID userId) {
		return settings.findById(userId).map(UserSettings::getLanguage).orElse("es");
	}

	private static ApiException invalidToken() {
		return ApiException.badRequest("invalid-token", "The link is invalid or has expired");
	}

}
