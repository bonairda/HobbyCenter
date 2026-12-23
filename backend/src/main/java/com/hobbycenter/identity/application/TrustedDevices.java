package com.hobbycenter.identity.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.web.ClientInfo;

/**
 * Dispositivos en los que la persona pidió no volver a escribir el código de la verificación en dos
 * pasos (ADR-258). El navegador guarda un secreto en una cookie y aquí solo está su hash. Dura 30
 * días desde que se escribió el código, sin alargarse con el uso; la contraseña (o Google) se pide
 * igual.
 */
@Service
@Transactional
public class TrustedDevices {

	public static final Duration TTL = Duration.ofDays(30);

	public record Trusted(UUID id, String device, Instant until) {
	}

	private final JdbcClient jdbc;

	private final SecurityHistory history;

	private final Clock clock;

	TrustedDevices(JdbcClient jdbc, SecurityHistory history, Clock clock) {
		this.jdbc = jdbc;
		this.history = history;
		this.clock = clock;
	}

	/**
	 * Recuerda este dispositivo. Devuelve el secreto para la cookie, siempre nuevo: las demás cuentas
	 * que ya lo tenían en este navegador ({@code previous}) pasan a él, y el anterior deja de valer.
	 */
	public String remember(UUID userId, String previous, ClientInfo client) {
		Instant now = clock.instant();
		String token = TokenHasher.newToken();
		UUID device = client.deviceId() == null ? null : UUID.fromString(client.deviceId());
		if (previous != null && !previous.isBlank()) {
			String old = TokenHasher.hash(previous);
			jdbc.sql("DELETE FROM mfa_trusted_devices WHERE token_hash = :old AND (user_id = :u OR expires_at <= :now)")
				.param("old", old)
				.param("u", userId)
				.param("now", Timestamp.from(now))
				.update();
			jdbc.sql("UPDATE mfa_trusted_devices SET token_hash = :new WHERE token_hash = :old")
				.param("new", TokenHasher.hash(token))
				.param("old", old)
				.update();
		}
		jdbc.sql("""
				INSERT INTO mfa_trusted_devices (id, user_id, token_hash, device_id, user_agent, created_at, expires_at)
				VALUES (:id, :u, :h, :d, :ua, :now, :exp)
				""")
			.param("id", UUID.randomUUID())
			.param("u", userId)
			.param("h", TokenHasher.hash(token))
			.param("d", device)
			.param("ua", client.userAgent())
			.param("now", Timestamp.from(now))
			.param("exp", Timestamp.from(now.plus(TTL)))
			.update();
		history.record(userId, SecurityHistory.Type.DEVICE_TRUSTED, client.ip(), client.userAgent(), Map.of());
		return token;
	}

	@Transactional(readOnly = true)
	public boolean trusts(UUID userId, String token) {
		return token != null && !token.isBlank() && jdbc.sql("""
				SELECT count(*) > 0 FROM mfa_trusted_devices
				WHERE token_hash = :h AND user_id = :u AND expires_at > :now
				""")
			.param("h", TokenHasher.hash(token))
			.param("u", userId)
			.param("now", Timestamp.from(clock.instant()))
			.query(Boolean.class)
			.single();
	}

	@Transactional(readOnly = true)
	public List<Trusted> list(UUID userId) {
		return jdbc.sql("""
				SELECT id, user_agent, expires_at FROM mfa_trusted_devices
				WHERE user_id = :u AND expires_at > :now ORDER BY created_at DESC
				""")
			.param("u", userId)
			.param("now", Timestamp.from(clock.instant()))
			.query((rs, n) -> new Trusted(rs.getObject("id", UUID.class),
					DeviceNames.describe(rs.getString("user_agent"), LocaleContextHolder.getLocale()),
					rs.getTimestamp("expires_at").toInstant()))
			.list();
	}

	/** Olvida todos: el próximo inicio de sesión pide el código en cualquier sitio. */
	public void forgetAll(UUID userId) {
		jdbc.sql("DELETE FROM mfa_trusted_devices WHERE user_id = :u").param("u", userId).update();
	}

	/** Olvida el dispositivo de una sesión que se cierra desde otro sitio. */
	void forgetSession(UUID userId, UUID sessionId) {
		jdbc.sql("""
				DELETE FROM mfa_trusted_devices WHERE user_id = :u
				AND device_id IN (SELECT device_id FROM refresh_tokens WHERE user_id = :u AND family_id = :f)
				""")
			.param("u", userId)
			.param("f", sessionId)
			.update();
	}

	/** Olvida todos menos el de esta sesión. */
	void forgetOthers(UUID userId, UUID currentSession) {
		jdbc.sql("""
				DELETE FROM mfa_trusted_devices t WHERE t.user_id = :u
				AND NOT EXISTS (SELECT 1 FROM refresh_tokens r
				                WHERE r.user_id = :u AND r.family_id = :f AND r.device_id = t.device_id)
				""")
			.param("u", userId)
			.param("f", currentSession == null ? new UUID(0, 0) : currentSession)
			.update();
	}

	void purgeExpired() {
		jdbc.sql("DELETE FROM mfa_trusted_devices WHERE expires_at <= :now")
			.param("now", Timestamp.from(clock.instant()))
			.update();
	}

}
