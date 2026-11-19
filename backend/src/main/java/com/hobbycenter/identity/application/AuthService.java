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

	public record Session(UUID userId, String refreshToken) {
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

	AuthService(UserRepository users, ProfileRepository profiles, UserSettingsRepository settings, RoleRepository roles,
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
		this.entitlements = entitlements;
		this.mails = mails;
		this.systemSettings = systemSettings;
		this.adminBootstrap = adminBootstrap;
		this.props = props;
		this.events = events;
		this.clock = clock;
	}

	@Transactional
	public User register(String email, String username, String password, String language, ClientInfo client) {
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
		sendVerification(user, language);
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
	public void resendVerification(String email) {
		users.findActiveByEmail(User.normalizeEmail(email))
			.filter(u -> u.getStatus() == UserStatus.PENDING_VERIFICATION)
			.ifPresent(u -> sendVerification(u, languageOf(u.getId())));
	}

	/**
	 * Login con email o username. Solo cuentas ACTIVE (email verificado y no
	 * suspendidas). Los errores no distinguen usuario inexistente de contraseña
	 * incorrecta.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public Session login(String identifier, String password, ClientInfo client) {
		String id = identifier.trim().toLowerCase(java.util.Locale.ROOT);
		Optional<User> found = id.contains("@") ? users.findActiveByEmail(id) : users.findActiveByUsername(id);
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
		user.recordLogin(clock.instant());
		String refresh = refreshTokens.create(user.getId(), client);
		events.publishEvent(new UserLoggedIn(user.getId(), client.ip(), client.userAgent()));
		return new Session(user.getId(), refresh);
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
		return new Session(user.getId(), rotation.newToken());
	}

	@Transactional
	public void logout(String refreshToken) {
		if (refreshToken != null) {
			refreshTokens.revokeSession(refreshToken);
		}
	}

	/** Siempre responde igual, exista o no el email (evita enumeración). */
	@Transactional
	public void forgotPassword(String email) {
		users.findActiveByEmail(User.normalizeEmail(email)).filter(User::canAuthenticate).ifPresent(user -> {
			Instant now = clock.instant();
			emailTokens.invalidateAll(user.getId(), EmailToken.Type.RESET_PASSWORD, now);
			String raw = TokenHasher.newToken();
			emailTokens.save(new EmailToken(user.getId(), EmailToken.Type.RESET_PASSWORD, TokenHasher.hash(raw),
					now.plus(props.resetPasswordTtl()), now));
			mails.sendPasswordReset(user.getEmail(), user.getUsername(), languageOf(user.getId()), raw);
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

	private void sendVerification(User user, String language) {
		Instant now = clock.instant();
		emailTokens.invalidateAll(user.getId(), EmailToken.Type.VERIFY_EMAIL, now);
		String raw = TokenHasher.newToken();
		emailTokens.save(new EmailToken(user.getId(), EmailToken.Type.VERIFY_EMAIL, TokenHasher.hash(raw),
				now.plus(props.verifyEmailTtl()), now));
		mails.sendVerification(user.getEmail(), user.getUsername(), language, raw);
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
