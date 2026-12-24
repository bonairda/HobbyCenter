package com.hobbycenter.notification.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.hobbycenter.shared.Ids;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Acceso a notifications y notification_preferences. */
@Repository
class NotificationStore {

	static final String IN_APP = "IN_APP";

	static final String EMAIL = "EMAIL";

	static final String WEB_PUSH = "WEB_PUSH";

	/** Push a la app móvil (FCM, ADR-058); usa la misma preferencia que WEB_PUSH («push»). */
	static final String MOBILE_PUSH = "MOBILE_PUSH";

	static final java.util.List<String> CHANNELS = java.util.List.of(IN_APP, EMAIL, WEB_PUSH);

	record Notification(UUID id, UUID recipientId, String type, UUID actorId, Map<String, Object> payload,
			Instant readAt, Instant createdAt) {
	}

	private final JdbcClient jdbc;

	private final JsonMapper json;

	NotificationStore(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	UUID insert(UUID recipient, NotificationType type, UUID actor, Map<String, Object> payload, Instant now) {
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO notifications (id, recipient_id, type, actor_id, payload, created_at)
				VALUES (:id, :r, :type, :actor, CAST(:payload AS jsonb), :now)
				""")
			.param("id", id)
			.param("r", recipient)
			.param("type", type.name())
			.param("actor", actor)
			.param("payload", json.writeValueAsString(payload))
			.param("now", Timestamp.from(now))
			.update();
		return id;
	}

	java.util.Optional<Notification> find(UUID id) {
		return jdbc.sql("SELECT id, recipient_id, type, actor_id, payload::text AS payload, read_at, created_at FROM notifications WHERE id = :id")
			.param("id", id)
			.query(this::map)
			.optional();
	}

	/** Sin leer creadas después de {@code since}, más recientes primero. */
	List<Notification> unreadSince(UUID recipient, Instant since, int limit) {
		return jdbc.sql("""
				SELECT id, recipient_id, type, actor_id, payload::text AS payload, read_at, created_at FROM notifications
				WHERE recipient_id = :r AND read_at IS NULL AND created_at > :since ORDER BY id DESC LIMIT :limit
				""")
			.param("r", recipient)
			.param("since", Timestamp.from(since))
			.param("limit", limit)
			.query(this::map)
			.list();
	}

	/** Canal activado globalmente (tabla notification_channels). */
	boolean channelEnabled(String channel) {
		return jdbc.sql("SELECT enabled FROM notification_channels WHERE code = :c")
			.param("c", channel)
			.query(Boolean.class)
			.optional()
			.orElse(false);
	}

	List<Notification> page(UUID recipient, boolean unreadOnly, UUID before, int limit) {
		return jdbc.sql("""
				SELECT id, recipient_id, type, actor_id, payload::text AS payload, read_at, created_at FROM notifications
				WHERE recipient_id = :r AND (:unread = false OR read_at IS NULL)
				  AND (CAST(:before AS uuid) IS NULL OR id < CAST(:before AS uuid))
				ORDER BY id DESC LIMIT :limit
				""")
			.param("r", recipient)
			.param("unread", unreadOnly)
			.param("before", before)
			.param("limit", limit)
			.query(this::map)
			.list();
	}

	/** ¿Tiene ya sin leer un aviso de trabajo pendiente de ese tipo? */
	boolean hasUnreadStaffReview(UUID recipient, String kind) {
		return jdbc.sql("""
				SELECT count(*) > 0 FROM notifications
				WHERE recipient_id = :u AND type = 'STAFF_REVIEW' AND read_at IS NULL AND payload ->> 'kind' = :kind
				""").param("u", recipient).param("kind", kind).query(Boolean.class).single();
	}

	long unreadCount(UUID recipient) {
		return jdbc.sql("SELECT count(*) FROM notifications WHERE recipient_id = :r AND read_at IS NULL")
			.param("r", recipient)
			.query(Long.class)
			.single();
	}

	void markRead(UUID recipient, Collection<UUID> ids, Instant now) {
		if (ids == null || ids.isEmpty()) {
			jdbc.sql("UPDATE notifications SET read_at = :now WHERE recipient_id = :r AND read_at IS NULL")
				.param("r", recipient)
				.param("now", Timestamp.from(now))
				.update();
			return;
		}
		jdbc.sql("UPDATE notifications SET read_at = :now WHERE recipient_id = :r AND read_at IS NULL AND id IN (:ids)")
			.param("r", recipient)
			.param("ids", ids)
			.param("now", Timestamp.from(now))
			.update();
	}

	/** Marca leídos los avisos de un hilo de la bandeja de mensajes; devuelve cuántos había. */
	int markThreadRead(UUID recipient, String source, UUID threadId, Instant now) {
		String key = switch (source) {
			case "DIRECT" -> "conversationId";
			case "MARKETPLACE" -> "transactionId";
			case "RESERVATION" -> "reservationId";
			case "SUPPORT" -> "ticketId";
			default -> null;
		};
		return key == null ? 0 : jdbc.sql("""
				UPDATE notifications SET read_at = :now
				WHERE recipient_id = :r AND read_at IS NULL AND payload ->> :key = :id
				""")
			.param("r", recipient)
			.param("key", key)
			.param("id", threadId.toString())
			.param("now", Timestamp.from(now))
			.update();
	}

	int deleteReadBefore(Instant before) {
		return jdbc.sql("DELETE FROM notifications WHERE read_at IS NOT NULL AND created_at < :before")
			.param("before", Timestamp.from(before))
			.update();
	}

	/**
	 * Preferencias guardadas: clave {@code TIPO:CANAL} → activada. Sin fila vale el
	 * valor por defecto del tipo ({@link NotificationType#defaultFor}).
	 */
	Map<String, Boolean> preferences(UUID userId) {
		Map<String, Boolean> result = new HashMap<>();
		jdbc.sql("SELECT type, channel, enabled FROM notification_preferences WHERE user_id = :u")
			.param("u", userId)
			.query((rs, n) -> result.put(rs.getString("type") + ":" + rs.getString("channel"), rs.getBoolean("enabled")))
			.list();
		return result;
	}

	boolean enabled(UUID userId, NotificationType type, String requestedChannel) {
		// La preferencia «push» vale para el navegador y para la app
		String channel = MOBILE_PUSH.equals(requestedChannel) ? WEB_PUSH : requestedChannel;
		if (type.mandatory) {
			return type.defaultFor(channel);
		}
		return jdbc.sql("SELECT enabled FROM notification_preferences WHERE user_id = :u AND type = :t AND channel = :c")
			.param("u", userId)
			.param("t", type.name())
			.param("c", channel)
			.query(Boolean.class)
			.optional()
			.orElse(type.defaultFor(channel));
	}

	/** Cuántas de estas personas lo reciben por ese canal, en una consulta: solo se guarda lo que alguien cambió. */
	long countEnabled(Set<UUID> people, NotificationType type, String channel) {
		boolean byDefault = type.defaultFor(channel);
		if (type.mandatory) {
			return byDefault ? people.size() : 0;
		}
		long changed = jdbc
			.sql("SELECT user_id FROM notification_preferences WHERE type = :t AND channel = :c AND enabled <> :d")
			.param("t", type.name())
			.param("c", channel)
			.param("d", byDefault)
			.query(UUID.class)
			.list()
			.stream()
			.filter(people::contains)
			.count();
		return byDefault ? people.size() - changed : changed;
	}

	void setPreference(UUID userId, NotificationType type, String channel, boolean enabled) {
		jdbc.sql("""
				INSERT INTO notification_preferences (user_id, type, channel, enabled) VALUES (:u, :t, :c, :e)
				ON CONFLICT (user_id, type, channel) DO UPDATE SET enabled = EXCLUDED.enabled
				""")
			.param("u", userId)
			.param("t", type.name())
			.param("c", channel)
			.param("e", enabled)
			.update();
	}

	// --- Resumen ---------------------------------------------------------------------------

	String digest(UUID userId) {
		return jdbc.sql("SELECT digest FROM notification_settings WHERE user_id = :u")
			.param("u", userId)
			.query(String.class)
			.optional()
			.orElse("NONE");
	}

	void setDigest(UUID userId, String digest) {
		setDigest(userId, digest, false);
	}

	void setDigest(UUID userId, String digest, boolean groupEmails) {
		jdbc.sql("""
				INSERT INTO notification_settings (user_id, digest, group_emails) VALUES (:u, :d, :g)
				ON CONFLICT (user_id) DO UPDATE SET digest = EXCLUDED.digest, group_emails = EXCLUDED.group_emails
				""").param("u", userId).param("d", digest).param("g", groupEmails).update();
	}

	/** Agrupa los avisos en el resumen (no se manda un email por aviso); solo con resumen activo. */
	boolean groupsEmails(UUID userId) {
		return jdbc.sql("SELECT group_emails AND digest <> 'NONE' FROM notification_settings WHERE user_id = :u")
			.param("u", userId)
			.query(Boolean.class)
			.optional()
			.orElse(false);
	}

	boolean groupEmailsSetting(UUID userId) {
		return jdbc.sql("SELECT group_emails FROM notification_settings WHERE user_id = :u")
			.param("u", userId)
			.query(Boolean.class)
			.optional()
			.orElse(false);
	}

	/** Usuarios con resumen {@code digest} cuyo último envío es anterior a {@code before}. */
	List<UUID> digestDue(String digest, Instant before) {
		return jdbc.sql("""
				SELECT user_id FROM notification_settings
				WHERE digest = :d AND (last_digest_at IS NULL OR last_digest_at < :before)
				""").param("d", digest).param("before", Timestamp.from(before)).query(UUID.class).list();
	}

	Instant lastDigest(UUID userId) {
		return jdbc.sql("SELECT last_digest_at FROM notification_settings WHERE user_id = :u")
			.param("u", userId)
			.query((rs, n) -> rs.getTimestamp(1))
			.list()
			.stream()
			.filter(java.util.Objects::nonNull)
			.map(Timestamp::toInstant)
			.findFirst()
			.orElse(null);
	}

	void digestSent(UUID userId, Instant at) {
		jdbc.sql("UPDATE notification_settings SET last_digest_at = :at WHERE user_id = :u")
			.param("u", userId)
			.param("at", Timestamp.from(at))
			.update();
	}

	private Notification map(ResultSet rs, int n) throws SQLException {
		Timestamp read = rs.getTimestamp("read_at");
		return new Notification(rs.getObject("id", UUID.class), rs.getObject("recipient_id", UUID.class),
				rs.getString("type"), rs.getObject("actor_id", UUID.class),
				json.readValue(rs.getString("payload"), new TypeReference<Map<String, Object>>() {
				}), read == null ? null : read.toInstant(), rs.getTimestamp("created_at").toInstant());
	}

}
