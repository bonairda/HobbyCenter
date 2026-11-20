package com.hobbycenter.social.internal;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;

/**
 * Datos personales de Social: exportación (actividad, comentarios, reacciones,
 * menciones hechas) y borrado al anonimizar la cuenta (ADR-044).
 */
@Component
class SocialPersonalData implements PersonalDataContributor {

	private final JdbcClient jdbc;

	SocialPersonalData(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public String section() {
		return "activity";
	}

	@Override
	public Object export(UUID userId) {
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("activities", jdbc.sql("""
				SELECT id, verb, object_type, object_id, payload::text AS payload, visibility, created_at
				FROM activities WHERE actor_id = :u AND deleted_at IS NULL ORDER BY id
				""").param("u", userId).query().listOfRows());
		data.put("comments", jdbc.sql("""
				SELECT id, activity_id, body, parent_id, created_at
				FROM activity_comments WHERE author_id = :u AND deleted_at IS NULL ORDER BY created_at
				""").param("u", userId).query().listOfRows());
		data.put("reactions", jdbc.sql("SELECT activity_id, reaction, created_at FROM activity_reactions WHERE user_id = :u ORDER BY created_at")
			.param("u", userId)
			.query()
			.listOfRows());
		return data;
	}

	/** Borra todo lo social de la cuenta anonimizada (también lo que otros escribieron en su actividad). */
	@ApplicationModuleListener
	void on(UserAnonymized e) {
		UUID u = e.userId();
		String own = "SELECT id FROM activities WHERE actor_id = :u OR (object_type = 'USER' AND object_id = :u)";
		jdbc.sql("DELETE FROM mentions WHERE mentioned_user_id = :u OR author_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM activity_reactions WHERE user_id = :u OR activity_id IN (" + own + ")")
			.param("u", u)
			.update();
		jdbc.sql("UPDATE activity_comments SET parent_id = NULL WHERE parent_id IN "
				+ "(SELECT id FROM activity_comments WHERE author_id = :u OR activity_id IN (" + own + "))")
			.param("u", u)
			.update();
		jdbc.sql("DELETE FROM activity_comments WHERE author_id = :u OR activity_id IN (" + own + ")")
			.param("u", u)
			.update();
		jdbc.sql("DELETE FROM activities WHERE actor_id = :u OR (object_type = 'USER' AND object_id = :u)")
			.param("u", u)
			.update();
	}

}
