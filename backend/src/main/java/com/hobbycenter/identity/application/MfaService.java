package com.hobbycenter.identity.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.domain.Totp;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.domain.UserRepository;
import com.hobbycenter.identity.events.IdentityEvents.MfaDisabled;
import com.hobbycenter.identity.events.IdentityEvents.MfaEnabled;
import com.hobbycenter.identity.events.IdentityEvents.MfaRecoveryCodeUsed;
import com.hobbycenter.shared.crypto.SecretCipher;
import com.hobbycenter.shared.security.MfaGuard;
import com.hobbycenter.shared.security.MfaRequirement;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.ClientInfo;

/**
 * Verificación en dos pasos (ADR-093): app de códigos (TOTP) y 10 códigos de recuperación de un
 * solo uso. Al entrar con contraseña o Google, quien la tiene activada recibe un reto
 * ({@code mfa_challenges}, 5 minutos y 5 intentos) que se completa con un código.
 */
@Service
@Transactional
public class MfaService {

	static final Duration CHALLENGE_TTL = Duration.ofMinutes(5);

	static final int MAX_ATTEMPTS = 5;

	static final int RECOVERY_CODES = 10;

	static final int FAILURES = 20;

	/** Estado para la pantalla de seguridad. */
	public record Status(boolean enabled, Instant enabledAt, int recoveryCodesLeft, boolean required) {
	}

	/** Activación a medias: el secreto (para escribirlo a mano) y el enlace del QR. */
	public record Setup(String secret, String otpauthUri) {
	}

	/** Reto completado: la persona y adónde volver. */
	public record Passed(UUID userId, String returnUrl, boolean app, boolean recoveryCodeUsed) {
	}

	private final com.hobbycenter.shared.cluster.RateLimiter limiter;

	private final JdbcClient jdbc;

	private final SecretCipher cipher;

	private final UserRepository users;

	private final PasswordEncoder passwordEncoder;

	private final MfaGuard guard;

	private final Clock clock;

	private final ApplicationEventPublisher events;

	private final List<MfaRequirement> requirements;

	private final TrustedDevices trusted;

	MfaService(TrustedDevices trusted, JdbcClient jdbc, SecretCipher cipher, UserRepository users, PasswordEncoder passwordEncoder,
			MfaGuard guard, Clock clock, ApplicationEventPublisher events, List<MfaRequirement> requirements,
			com.hobbycenter.shared.cluster.RateLimiter limiter) {
		this.trusted = trusted;
		this.limiter = limiter;
		this.requirements = requirements;
		this.jdbc = jdbc;
		this.cipher = cipher;
		this.users = users;
		this.passwordEncoder = passwordEncoder;
		this.guard = guard;
		this.clock = clock;
		this.events = events;
	}

	@Transactional(readOnly = true)
	public boolean enabled(UUID userId) {
		return jdbc.sql("SELECT count(*) > 0 FROM user_mfa WHERE user_id = :u AND confirmed_at IS NOT NULL")
			.param("u", userId)
			.query(Boolean.class)
			.single();
	}

	/**
	 * La verificación es obligatoria para esta persona: entra en el panel de administración o forma
	 * parte del equipo de una tienda.
	 */
	@Transactional(readOnly = true)
	public boolean requiredFor(User user) {
		if (!guard.required()) {
			return false;
		}
		if (user.permissionCodes().contains("admin.access")) {
			return true;
		}
		return requirements.stream().anyMatch(r -> r.requiresMfa(user.getId()));
	}

	@Transactional(readOnly = true)
	public Status status(UUID userId) {
		User user = user(userId);
		Instant enabledAt = jdbc.sql("SELECT confirmed_at FROM user_mfa WHERE user_id = :u")
			.param("u", userId)
			.query((rs, n) -> {
				Timestamp t = rs.getTimestamp(1);
				return t == null ? null : t.toInstant();
			})
			.optional()
			.orElse(null);
		int left = jdbc.sql("SELECT count(*) FROM user_mfa_recovery_codes WHERE user_id = :u AND used_at IS NULL")
			.param("u", userId)
			.query(Integer.class)
			.single();
		return new Status(enabledAt != null, enabledAt, enabledAt == null ? 0 : left, requiredFor(user));
	}

	/** Empieza (o reinicia) la activación: secreto nuevo, aún sin confirmar. */
	public Setup setup(UUID userId) {
		User user = user(userId);
		if (enabled(userId)) {
			throw new ApiException(HttpStatus.CONFLICT, "mfa-already-enabled", "Two-step verification is already on");
		}
		String secret = Totp.newSecret();
		jdbc.sql("""
				INSERT INTO user_mfa (user_id, secret, confirmed_at, last_used_step, created_at)
				VALUES (:u, :s, NULL, 0, :now)
				ON CONFLICT (user_id) DO UPDATE SET secret = :s, confirmed_at = NULL, last_used_step = 0, created_at = :now
				""")
			.param("u", userId)
			.param("s", cipher.encrypt(secret))
			.param("now", Timestamp.from(clock.instant()))
			.update();
		return new Setup(secret, Totp.uri(secret, user.getEmail()));
	}

	/** Confirma la activación con un código de la app; devuelve los códigos de recuperación (solo esta vez). */
	public List<String> confirm(UUID userId, String code) {
		String secret = secret(userId, false)
			.orElseThrow(() -> ApiException.unprocessable("mfa-not-started", "Start the setup first"));
		accept(userId, secret, code);
		jdbc.sql("UPDATE user_mfa SET confirmed_at = :now WHERE user_id = :u")
			.param("u", userId)
			.param("now", Timestamp.from(clock.instant()))
			.update();
		events.publishEvent(new MfaEnabled(userId));
		return newRecoveryCodes(userId);
	}

	/** Desactiva con la contraseña (si la cuenta tiene) y un código; no si es obligatoria. */
	public void disable(UUID userId, String password, String code) {
		User user = user(userId);
		if (requiredFor(user)) {
			throw ApiException.forbidden("mfa-required-for-role", "Your role requires two-step verification");
		}
		if (user.getPasswordHash() != null
				&& (password == null || !passwordEncoder.matches(password, user.getPasswordHash()))) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid-credentials", "Wrong password");
		}
		verifyCodeOrRecovery(userId, code);
		remove(userId);
		events.publishEvent(new MfaDisabled(userId, userId));
	}

	/** Administración la quita (por ejemplo, si la persona perdió el móvil y sus códigos). */
	public void reset(UUID userId, UUID actorId) {
		user(userId);
		if (remove(userId) > 0) {
			events.publishEvent(new MfaDisabled(userId, actorId));
		}
	}

	/** Códigos de recuperación nuevos (invalidan los anteriores); pide un código de la app. */
	public List<String> regenerateRecoveryCodes(UUID userId, String code) {
		String secret = secret(userId, true)
			.orElseThrow(() -> ApiException.unprocessable("mfa-not-enabled", "Two-step verification is off"));
		accept(userId, secret, code);
		return newRecoveryCodes(userId);
	}

	// --- Inicio de sesión -----------------------------------------------------------------

	/** Reto para completar el inicio de sesión con un código. Devuelve el token (en claro). */
	public String challenge(UUID userId, String returnUrl, boolean app) {
		Instant now = clock.instant();
		jdbc.sql("DELETE FROM mfa_challenges WHERE expires_at < :now").param("now", Timestamp.from(now)).update();
		String token = TokenHasher.newToken();
		jdbc.sql("""
				INSERT INTO mfa_challenges (token_hash, user_id, return_url, app, expires_at)
				VALUES (:h, :u, :r, :app, :exp)
				""")
			.param("h", TokenHasher.hash(token))
			.param("u", userId)
			.param("r", returnUrl == null || returnUrl.isBlank() ? "/" : returnUrl)
			.param("app", app)
			.param("exp", Timestamp.from(now.plus(CHALLENGE_TTL)))
			.update();
		return token;
	}

	/**
	 * Completa el reto con un código de la app o de recuperación. Cada fallo cuenta; al quinto, el
	 * reto deja de valer y hay que volver a empezar.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public Passed pass(String token, String code, ClientInfo client) {
		Row row = pending(token);
		boolean recovery;
		try {
			recovery = verifyCodeOrRecovery(row.userId(), code);
		}
		catch (ApiException ex) {
			jdbc.sql("UPDATE mfa_challenges SET attempts = attempts + 1 WHERE token_hash = :h")
				.param("h", TokenHasher.hash(token.strip()))
				.update();
			throw ex;
		}
		return done(token, row, recovery);
	}

	/**
	 * Completa el reto sin código en un dispositivo recordado (ADR-258). Si no lo es, 401 y el reto
	 * sigue valiendo para escribirlo.
	 */
	@Transactional(noRollbackFor = ApiException.class)
	public Passed passTrusted(String token, String trustToken) {
		Row row = pending(token);
		if (!trusted.trusts(row.userId(), trustToken)) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "mfa-not-trusted", "This device is not remembered");
		}
		return done(token, row, false);
	}

	private record Row(UUID userId, String returnUrl, boolean app, int attempts) {
	}

	/** El reto sin terminar, con su fila bloqueada. */
	private Row pending(String token) {
		Row row = token == null || token.isBlank() ? null : jdbc.sql("""
				SELECT user_id, return_url, app, attempts FROM mfa_challenges
				WHERE token_hash = :h AND used_at IS NULL AND expires_at > :now
				FOR UPDATE
				""")
			.param("h", TokenHasher.hash(token.strip()))
			.param("now", Timestamp.from(clock.instant()))
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getInt(4)))
			.optional()
			.orElse(null);
		if (row == null || row.attempts() >= MAX_ATTEMPTS) {
			throw new ApiException(HttpStatus.UNAUTHORIZED, "mfa-challenge-expired",
					"The sign-in step expired, please start again");
		}
		return row;
	}

	private Passed done(String token, Row row, boolean recovery) {
		jdbc.sql("UPDATE mfa_challenges SET used_at = :now WHERE token_hash = :h")
			.param("h", TokenHasher.hash(token.strip()))
			.param("now", Timestamp.from(clock.instant()))
			.update();
		User user = user(row.userId());
		if (!user.canAuthenticate()) {
			throw ApiException.forbidden("account-suspended", "This account is not active");
		}
		return new Passed(row.userId(), row.returnUrl(), row.app(), recovery);
	}

	// --- Internos -------------------------------------------------------------------------

	/** @return true si se usó un código de recuperación */
	private boolean verifyCodeOrRecovery(UUID userId, String code) {
		String secret = secret(userId, true)
			.orElseThrow(() -> ApiException.unprocessable("mfa-not-enabled", "Two-step verification is off"));
		String clean = code == null ? "" : code.replaceAll("[\\s-]", "").toLowerCase(java.util.Locale.ROOT);
		if (clean.length() == Totp.DIGITS) {
			accept(userId, secret, clean);
			return false;
		}
		requireAttempts(userId);
		int used = jdbc.sql("""
				UPDATE user_mfa_recovery_codes SET used_at = :now
				WHERE id = (SELECT id FROM user_mfa_recovery_codes
				            WHERE user_id = :u AND code_hash = :h AND used_at IS NULL LIMIT 1)
				""")
			.param("u", userId)
			.param("h", TokenHasher.hash(clean))
			.param("now", Timestamp.from(clock.instant()))
			.update();
		if (used == 0) {
			throw invalidCode(userId);
		}
		events.publishEvent(new MfaRecoveryCodeUsed(userId));
		return true;
	}

	private void accept(UUID userId, String secret, String code) {
		requireAttempts(userId);
		long last = jdbc.sql("SELECT last_used_step FROM user_mfa WHERE user_id = :u FOR UPDATE")
			.param("u", userId)
			.query(Long.class)
			.single();
		OptionalLong step = Totp.verify(secret, code, clock.instant().getEpochSecond(), last);
		if (step.isEmpty()) {
			throw invalidCode(userId);
		}
		jdbc.sql("UPDATE user_mfa SET last_used_step = :s WHERE user_id = :u")
			.param("u", userId)
			.param("s", step.getAsLong())
			.update();
	}

	private List<String> newRecoveryCodes(UUID userId) {
		jdbc.sql("DELETE FROM user_mfa_recovery_codes WHERE user_id = :u").param("u", userId).update();
		List<String> codes = new ArrayList<>();
		java.security.SecureRandom random = new java.security.SecureRandom();
		String alphabet = "abcdefghjkmnpqrstuvwxyz23456789";
		for (int i = 0; i < RECOVERY_CODES; i++) {
			StringBuilder c = new StringBuilder();
			for (int j = 0; j < 10; j++) {
				c.append(alphabet.charAt(random.nextInt(alphabet.length())));
			}
			String code = c.substring(0, 5) + "-" + c.substring(5);
			codes.add(code);
			jdbc.sql("INSERT INTO user_mfa_recovery_codes (id, user_id, code_hash) VALUES (:id, :u, :h)")
				.param("id", UUID.randomUUID())
				.param("u", userId)
				.param("h", TokenHasher.hash(c.toString()))
				.update();
		}
		return codes;
	}

	private int remove(UUID userId) {
		trusted.forgetAll(userId);
		jdbc.sql("DELETE FROM user_mfa_recovery_codes WHERE user_id = :u").param("u", userId).update();
		return jdbc.sql("DELETE FROM user_mfa WHERE user_id = :u").param("u", userId).update();
	}

	private Optional<String> secret(UUID userId, boolean confirmed) {
		return jdbc.sql("SELECT secret FROM user_mfa WHERE user_id = :u AND (confirmed_at IS NOT NULL) = :c")
			.param("u", userId)
			.param("c", confirmed)
			.query((rs, n) -> rs.getBytes(1))
			.optional()
			.map(cipher::decrypt);
	}

	private User user(UUID userId) {
		return users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
	}

	/** Códigos fallados de una persona en una hora, en todos los sitios donde se piden (ADR-207). */
	private void requireAttempts(UUID userId) {
		if (limiter.exhausted("mfa|" + userId, FAILURES, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "login-locked", "Too many wrong codes, try again later");
		}
	}

	private ApiException invalidCode(UUID userId) {
		limiter.tryAcquire("mfa|" + userId, FAILURES, Duration.ofHours(1));
		return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "invalid-mfa-code", "The code is not valid",
				Map.of());
	}

}
