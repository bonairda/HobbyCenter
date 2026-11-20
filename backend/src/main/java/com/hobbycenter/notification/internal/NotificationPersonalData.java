package com.hobbycenter.notification.internal;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;

/** Datos personales de Notification: exportación de la bandeja y preferencias, y borrado. */
@Component
class NotificationPersonalData implements PersonalDataContributor {

	private final JdbcClient jdbc;

	NotificationPersonalData(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public String section() {
		return "notifications";
	}

	@Override
	public Object export(UUID userId) {
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("inbox", jdbc.sql("SELECT id, type, payload::text AS payload, read_at, created_at FROM notifications WHERE recipient_id = :u ORDER BY id")
			.param("u", userId)
			.query()
			.listOfRows());
		data.put("preferences", jdbc.sql("SELECT type, channel, enabled FROM notification_preferences WHERE user_id = :u ORDER BY type")
			.param("u", userId)
			.query()
			.listOfRows());
		data.put("settings", jdbc.sql("SELECT digest, last_digest_at FROM notification_settings WHERE user_id = :u")
			.param("u", userId)
			.query()
			.listOfRows());
		data.put("devices", jdbc.sql("SELECT platform, user_agent, created_at, last_seen_at FROM device_tokens WHERE user_id = :u")
			.param("u", userId)
			.query()
			.listOfRows());
		return data;
	}

	/** Borra la bandeja, las preferencias y los avisos que la cuenta provocó a otros. */
	@ApplicationModuleListener
	void on(UserAnonymized e) {
		jdbc.sql("DELETE FROM notifications WHERE recipient_id = :u OR actor_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM notification_preferences WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM notification_settings WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM device_tokens WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM notification_deliveries WHERE recipient_id = :u").param("u", e.userId()).update();
	}

}
