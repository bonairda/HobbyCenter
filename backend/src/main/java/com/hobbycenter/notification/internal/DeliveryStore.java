package com.hobbycenter.notification.internal;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.hobbycenter.shared.Ids;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Entregas por canal externo (notification_deliveries) y dispositivos push (device_tokens). */
@Repository
class DeliveryStore {

	/** Esperas entre reintentos: 1 min, 5 min, 30 min, 2 h, 12 h. */
	private static final List<Duration> BACKOFF = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5),
			Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(12));

	record Delivery(UUID id, UUID notificationId, UUID recipientId, String channel, int attempts) {
	}

	record Device(UUID id, UUID userId, String endpoint, String p256dh, String auth) {
	}

	private final JdbcClient jdbc;

	private final JsonMapper json;

	DeliveryStore(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	void create(UUID notificationId, UUID recipientId, String channel, Instant now) {
		jdbc.sql("""
				INSERT INTO notification_deliveries (id, notification_id, recipient_id, channel, next_attempt_at, created_at)
				VALUES (:id, :n, :r, :c, :now, :now) ON CONFLICT DO NOTHING
				""")
			.param("id", Ids.newId())
			.param("n", notificationId)
			.param("r", recipientId)
			.param("c", channel)
			.param("now", Timestamp.from(now))
			.update();
	}

	/**
	 * Reserva hasta {@code limit} entregas pendientes y vencidas (las aplaza un minuto para
	 * que otra ejecución no las coja a la vez).
	 */
	List<Delivery> claim(Instant now, int limit) {
		return jdbc.sql("""
				UPDATE notification_deliveries SET next_attempt_at = :lease
				WHERE id IN (SELECT id FROM notification_deliveries
				             WHERE status = 'PENDING' AND next_attempt_at <= :now
				             ORDER BY next_attempt_at LIMIT :limit FOR UPDATE SKIP LOCKED)
				RETURNING id, notification_id, recipient_id, channel, attempts
				""")
			.param("now", Timestamp.from(now))
			.param("lease", Timestamp.from(now.plus(Duration.ofMinutes(1))))
			.param("limit", limit)
			.query((rs, n) -> new Delivery(rs.getObject("id", UUID.class), rs.getObject("notification_id", UUID.class),
					rs.getObject("recipient_id", UUID.class), rs.getString("channel"), rs.getInt("attempts")))
			.list();
	}

	void sent(UUID id, Instant now) {
		jdbc.sql("UPDATE notification_deliveries SET status = 'SENT', attempts = attempts + 1, sent_at = :now, last_error = NULL WHERE id = :id")
			.param("id", id)
			.param("now", Timestamp.from(now))
			.update();
	}

	void skipped(UUID id, String reason) {
		jdbc.sql("UPDATE notification_deliveries SET status = 'SKIPPED', last_error = :e WHERE id = :id")
			.param("id", id)
			.param("e", truncate(reason))
			.update();
	}

	/** Fallo: se reintenta con espera creciente hasta {@code maxAttempts}; después, FAILED. */
	void failed(Delivery d, String error, int maxAttempts, Instant now) {
		int attempts = d.attempts() + 1;
		boolean last = attempts >= maxAttempts;
		Duration wait = BACKOFF.get(Math.min(attempts - 1, BACKOFF.size() - 1));
		jdbc.sql("""
				UPDATE notification_deliveries SET attempts = :a, last_error = :e, status = :s, next_attempt_at = :next
				WHERE id = :id
				""")
			.param("id", d.id())
			.param("a", attempts)
			.param("e", truncate(error))
			.param("s", last ? "FAILED" : "PENDING")
			.param("next", Timestamp.from(now.plus(wait)))
			.update();
	}

	// --- Dispositivos -------------------------------------------------------------------------

	/** Alta o actualización de una suscripción Web Push (el endpoint es único). */
	void saveDevice(UUID userId, String endpoint, String p256dh, String auth, String userAgent, Instant now) {
		jdbc.sql("""
				INSERT INTO device_tokens (id, user_id, platform, token, keys, user_agent, created_at, last_seen_at)
				VALUES (:id, :u, 'WEB', :t, CAST(:keys AS jsonb), :ua, :now, :now)
				ON CONFLICT (token) DO UPDATE SET user_id = EXCLUDED.user_id, keys = EXCLUDED.keys,
				  user_agent = EXCLUDED.user_agent, last_seen_at = EXCLUDED.last_seen_at
				""")
			.param("id", Ids.newId())
			.param("u", userId)
			.param("t", endpoint)
			.param("keys", json.writeValueAsString(Map.of("p256dh", p256dh, "auth", auth)))
			.param("ua", userAgent == null ? null : userAgent.length() > 300 ? userAgent.substring(0, 300) : userAgent)
			.param("now", Timestamp.from(now))
			.update();
	}

	/** Alta o actualización del token FCM de la app móvil (el token es único). */
	void saveMobileDevice(UUID userId, String platform, String token, String userAgent, Instant now) {
		jdbc.sql("""
				INSERT INTO device_tokens (id, user_id, platform, token, user_agent, created_at, last_seen_at)
				VALUES (:id, :u, :p, :t, :ua, :now, :now)
				ON CONFLICT (token) DO UPDATE SET user_id = EXCLUDED.user_id, platform = EXCLUDED.platform,
				  user_agent = EXCLUDED.user_agent, last_seen_at = EXCLUDED.last_seen_at
				""")
			.param("id", Ids.newId())
			.param("u", userId)
			.param("p", platform)
			.param("t", token)
			.param("ua", userAgent == null ? null : userAgent.length() > 300 ? userAgent.substring(0, 300) : userAgent)
			.param("now", Timestamp.from(now))
			.update();
	}

	/** Dispositivo móvil: id y token FCM. */
	record MobileDevice(UUID id, String token) {
	}

	List<MobileDevice> mobileDevices(UUID userId) {
		return jdbc.sql("SELECT id, token FROM device_tokens WHERE user_id = :u AND platform IN ('ANDROID', 'IOS')")
			.param("u", userId)
			.query((rs, n) -> new MobileDevice(rs.getObject(1, UUID.class), rs.getString(2)))
			.list();
	}

	void deleteDevice(UUID userId, String endpoint) {
		jdbc.sql("DELETE FROM device_tokens WHERE user_id = :u AND token = :t")
			.param("u", userId)
			.param("t", endpoint)
			.update();
	}

	void deleteDevice(UUID id) {
		jdbc.sql("DELETE FROM device_tokens WHERE id = :id").param("id", id).update();
	}

	List<Device> devices(UUID userId) {
		return jdbc.sql("SELECT id, user_id, token, keys::text AS keys FROM device_tokens WHERE user_id = :u AND platform = 'WEB'")
			.param("u", userId)
			.query((rs, n) -> {
				Map<String, String> keys = json.readValue(rs.getString("keys"), new TypeReference<Map<String, String>>() {
				});
				return new Device(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
						rs.getString("token"), keys.get("p256dh"), keys.get("auth"));
			})
			.list();
	}

	private static String truncate(String s) {
		return s == null ? null : s.length() > 1000 ? s.substring(0, 1000) : s;
	}

}
