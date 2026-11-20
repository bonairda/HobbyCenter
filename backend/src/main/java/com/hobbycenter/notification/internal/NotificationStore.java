package com.hobbycenter.notification.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

	record Notification(UUID id, UUID recipientId, String type, UUID actorId, Map<String, Object> payload,
			Instant readAt, Instant createdAt) {
	}

	private final JdbcClient jdbc;

	private final JsonMapper json;

	NotificationStore(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	void insert(UUID recipient, NotificationType type, UUID actor, Map<String, Object> payload, Instant now) {
		jdbc.sql("""
				INSERT INTO notifications (id, recipient_id, type, actor_id, payload, created_at)
				VALUES (:id, :r, :type, :actor, CAST(:payload AS jsonb), :now)
				""")
			.param("id", Ids.newId())
			.param("r", recipient)
			.param("type", type.name())
			.param("actor", actor)
			.param("payload", json.writeValueAsString(payload))
			.param("now", Timestamp.from(now))
			.update();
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

	int deleteReadBefore(Instant before) {
		return jdbc.sql("DELETE FROM notifications WHERE read_at IS NOT NULL AND created_at < :before")
			.param("before", Timestamp.from(before))
			.update();
	}

	/** Preferencias guardadas (tipo → activada); los tipos sin fila están activados. */
	Map<String, Boolean> preferences(UUID userId) {
		Map<String, Boolean> result = new HashMap<>();
		jdbc.sql("SELECT type, enabled FROM notification_preferences WHERE user_id = :u AND channel = 'IN_APP'")
			.param("u", userId)
			.query((rs, n) -> result.put(rs.getString("type"), rs.getBoolean("enabled")))
			.list();
		return result;
	}

	boolean enabled(UUID userId, NotificationType type) {
		return jdbc.sql("SELECT enabled FROM notification_preferences WHERE user_id = :u AND type = :t AND channel = 'IN_APP'")
			.param("u", userId)
			.param("t", type.name())
			.query(Boolean.class)
			.optional()
			.orElse(true);
	}

	void setPreference(UUID userId, NotificationType type, boolean enabled) {
		jdbc.sql("""
				INSERT INTO notification_preferences (user_id, type, channel, enabled) VALUES (:u, :t, 'IN_APP', :e)
				ON CONFLICT (user_id, type, channel) DO UPDATE SET enabled = EXCLUDED.enabled
				""")
			.param("u", userId)
			.param("t", type.name())
			.param("e", enabled)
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
