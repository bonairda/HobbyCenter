package com.hobbycenter.identity.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.domain.RefreshTokenRepository;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.domain.UserSettings;
import com.hobbycenter.identity.domain.UserSettingsRepository;
import com.hobbycenter.identity.events.IdentityEvents.NewDeviceSignIn;
import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.ClientInfo;

/**
 * Seguridad de la cuenta vista por la propia persona (ADR-093): sus sesiones abiertas, cerrar
 * una o todas las demás, y el aviso por email cuando entra desde un dispositivo nuevo.
 */
@Service
public class AccountSecurityService {

	/** Una sesión abierta (familia de refresh tokens). */
	public record OpenSession(UUID id, Instant startedAt, Instant lastUsedAt, String userAgent, String device,
			String ip, boolean mfa, boolean current) {
	}

	private final JdbcClient jdbc;

	private final RefreshTokenRepository refreshTokens;

	private final UserSettingsRepository settings;

	private final IdentityMails mails;

	private final SecurityHistory history;

	private final Clock clock;

	private final ApplicationEventPublisher events;

	private final TrustedDevices trusted;

	AccountSecurityService(TrustedDevices trusted, JdbcClient jdbc, RefreshTokenRepository refreshTokens, UserSettingsRepository settings,
			IdentityMails mails, SecurityHistory history, Clock clock, ApplicationEventPublisher events) {
		this.trusted = trusted;
		this.jdbc = jdbc;
		this.refreshTokens = refreshTokens;
		this.settings = settings;
		this.mails = mails;
		this.history = history;
		this.clock = clock;
		this.events = events;
	}

	@Transactional(readOnly = true)
	public List<OpenSession> sessions(UUID userId, UUID currentSession) {
		return jdbc.sql("""
				SELECT family_id, min(created_at) AS started, max(created_at) AS last_used,
				       (array_agg(user_agent ORDER BY created_at DESC))[1] AS ua,
				       host((array_agg(ip ORDER BY created_at DESC))[1]) AS ip, bool_or(mfa) AS mfa
				FROM refresh_tokens
				WHERE user_id = :u
				GROUP BY family_id
				HAVING bool_or(revoked_at IS NULL AND expires_at > now())
				ORDER BY max(created_at) DESC
				""")
			.param("u", userId)
			.query((rs, n) -> {
				UUID id = rs.getObject("family_id", UUID.class);
				String ua = rs.getString("ua");
				return new OpenSession(id, rs.getTimestamp("started").toInstant(),
						rs.getTimestamp("last_used").toInstant(), ua, DeviceNames.describe(ua, org.springframework.context.i18n.LocaleContextHolder.getLocale()),
						rs.getString("ip"), rs.getBoolean("mfa"), id.equals(currentSession));
			})
			.list();
	}

	/** Cierra una sesión propia. */
	@Transactional
	public void close(UUID userId, UUID sessionId) {
		int count = jdbc.sql("UPDATE refresh_tokens SET revoked_at = :now WHERE user_id = :u AND family_id = :f AND revoked_at IS NULL")
			.param("now", Timestamp.from(clock.instant()))
			.param("u", userId)
			.param("f", sessionId)
			.update();
		if (count == 0) {
			throw ApiException.notFound("Session");
		}
		trusted.forgetSession(userId, sessionId);
	}

	/** Cierra todas las sesiones salvo la actual. Devuelve cuántas se cerraron. */
	@Transactional
	public int closeOthers(UUID userId, UUID currentSession) {
		long before = sessions(userId, currentSession).stream().filter(s -> !s.current()).count();
		refreshTokens.revokeAllOfUserExcept(userId, currentSession == null ? new UUID(0, 0) : currentSession,
				clock.instant());
		trusted.forgetOthers(userId, currentSession);
		return (int) before;
	}

	/**
	 * Apunta el dispositivo del inicio de sesión. Si la persona ya había entrado antes desde otro y
	 * este es nuevo, le avisa por email (y queda en su historial).
	 */
	@Transactional
	public void signedIn(User user, ClientInfo client) {
		UUID device = parse(client.deviceId());
		if (device == null) {
			return;
		}
		Instant now = clock.instant();
		int updated = jdbc.sql("UPDATE user_devices SET last_seen = :now, user_agent = :ua WHERE user_id = :u AND device_id = :d")
			.param("now", Timestamp.from(now))
			.param("ua", client.userAgent())
			.param("u", user.getId())
			.param("d", device)
			.update();
		if (updated > 0) {
			return;
		}
		boolean hadOthers = jdbc.sql("SELECT count(*) > 0 FROM user_devices WHERE user_id = :u")
			.param("u", user.getId())
			.query(Boolean.class)
			.single();
		jdbc.sql("""
				INSERT INTO user_devices (user_id, device_id, user_agent, first_seen, last_seen)
				VALUES (:u, :d, :ua, :now, :now) ON CONFLICT DO NOTHING
				""")
			.param("u", user.getId())
			.param("d", device)
			.param("ua", client.userAgent())
			.param("now", Timestamp.from(now))
			.update();
		if (hadOthers) {
			String language = settings.findById(user.getId()).map(UserSettings::getLanguage).orElse("es");
			String where = DeviceNames.describe(client.userAgent(), Locale.forLanguageTag(language))
					+ (client.ip() == null ? "" : " · IP " + client.ip());
			mails.sendNewSignIn(user.getEmail(), user.getUsername(), language, where);
			events.publishEvent(new NewDeviceSignIn(user.getId(), client.ip(), client.userAgent()));
		}
	}

	/** Historial de más de un año y dispositivos sin usar en un año (ADR-054: una instancia). */
	@Scheduled(cron = "0 40 3 * * *")
	public void purge() {
		ClusterLock.exclusively("identity.security-purge", Duration.ofMinutes(10), () -> {
			history.purgeOld();
			trusted.purgeExpired();
			jdbc.sql("DELETE FROM user_devices WHERE last_seen < :before")
				.param("before", Timestamp.from(clock.instant().minus(Duration.ofDays(365))))
				.update();
		});
	}

	/** Nombre legible del dispositivo en el idioma de la petición. */
	public static String describe(String userAgent) {
		return DeviceNames.describe(userAgent, org.springframework.context.i18n.LocaleContextHolder.getLocale());
	}

	private static UUID parse(String id) {
		try {
			return id == null ? null : UUID.fromString(id);
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

}
