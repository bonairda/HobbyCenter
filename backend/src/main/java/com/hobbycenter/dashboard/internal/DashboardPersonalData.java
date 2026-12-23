package com.hobbycenter.dashboard.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;

/**
 * Datos personales de Dashboard: exporta los dashboards (con sus widgets) y las plantillas
 * compartidas. Al anonimizar, los dashboards se borran y las plantillas compartidas quedan
 * sin autor (las pueden estar usando otras personas).
 */
@Component
class DashboardPersonalData implements PersonalDataContributor {

	private final JdbcClient jdbc;

	DashboardPersonalData(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public String section() {
		return "dashboards";
	}

	@Override
	public Object export(UUID userId) {
		List<Map<String, Object>> dashboards = jdbc.sql("""
				SELECT id, name, hobby_id, is_default, visibility, theme_code, created_at, updated_at FROM dashboards
				WHERE user_id = :u AND deleted_at IS NULL ORDER BY created_at
				""").param("u", userId).query().listOfRows();
		List<Map<String, Object>> widgets = jdbc.sql("""
				SELECT w.dashboard_id, w.widget_code, w.position, w.x, w.y, w.w, w.h, w.config FROM dashboard_widgets w
				JOIN dashboards d ON d.id = w.dashboard_id WHERE d.user_id = :u AND d.deleted_at IS NULL ORDER BY w.position
				""").param("u", userId).query().listOfRows();
		for (Map<String, Object> d : dashboards) {
			d.put("widgets", widgets.stream().filter(w -> w.get("dashboard_id").equals(d.get("id"))).map(w -> {
				Map<String, Object> copy = new LinkedHashMap<>(w);
				copy.remove("dashboard_id");
				return copy;
			}).toList());
		}
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("dashboards", dashboards);
		data.put("sharedTemplates", jdbc.sql("""
				SELECT id, name_i18n, description_i18n, hobby_id, layout, is_public, created_at FROM dashboard_templates
				WHERE author_user_id = :u ORDER BY created_at
				""").param("u", userId).query().listOfRows());
		data.put("ratings", jdbc.sql("SELECT dashboard_id, stars, rated_at FROM dashboard_ratings WHERE user_id = :u ORDER BY rated_at")
			.param("u", userId)
			.query()
			.listOfRows());
		return data;
	}

	@ApplicationModuleListener
	void on(UserAnonymized e) {
		jdbc.sql("DELETE FROM dashboard_ratings WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM dashboards WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("UPDATE dashboard_templates SET author_user_id = NULL WHERE author_user_id = :u").param("u", e.userId()).update();
	}

}
