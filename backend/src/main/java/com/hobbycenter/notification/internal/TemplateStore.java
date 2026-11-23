package com.hobbycenter.notification.internal;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.hobbycenter.shared.cluster.ClusterEvents;
import com.hobbycenter.shared.i18n.I18n;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Textos de email y push por tipo de notificación (y el resumen, {@code DIGEST}),
 * editables desde administración (ADR-045). Se cachean en memoria y se invalidan al
 * guardar. Marcadores: {@code {actor}}, {@code {title}}, {@code {reason}},
 * {@code {count}}.
 */
@Repository
class TemplateStore {

	static final String DIGEST = "DIGEST";

	record Template(String code, Map<String, String> title, Map<String, String> body, Instant updatedAt) {

		/** Texto en el idioma pedido (o el de respaldo) con los marcadores sustituidos. */
		String title(String language, Map<String, String> values) {
			return fill(I18n.resolve(title, Locale.forLanguageTag(language)), values);
		}

		String body(String language, Map<String, String> values) {
			return fill(I18n.resolve(body, Locale.forLanguageTag(language)), values);
		}

		private static String fill(String text, Map<String, String> values) {
			String result = text == null ? "" : text;
			for (Map.Entry<String, String> e : values.entrySet()) {
				result = result.replace("{" + e.getKey() + "}", e.getValue() == null ? "" : e.getValue());
			}
			return result;
		}

	}

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final Map<String, Template> cache = new ConcurrentHashMap<>();

	private final ClusterEvents cluster;

	TemplateStore(JdbcClient jdbc, JsonMapper json, ClusterEvents cluster) {
		this.jdbc = jdbc;
		this.json = json;
		this.cluster = cluster;
		cluster.subscribe("hc_notification_templates", payload -> cache.clear());
	}

	Optional<Template> find(String code) {
		if (cache.isEmpty()) {
			all().forEach(t -> cache.put(t.code(), t));
		}
		return Optional.ofNullable(cache.get(code));
	}

	List<Template> all() {
		return jdbc.sql("SELECT code, title_i18n::text AS title, body_i18n::text AS body, updated_at FROM notification_templates ORDER BY code")
			.query((rs, n) -> new Template(rs.getString("code"), map(rs.getString("title")), map(rs.getString("body")),
					rs.getTimestamp("updated_at").toInstant()))
			.list();
	}

	void update(String code, Map<String, String> title, Map<String, String> body, UUID userId, Instant now) {
		int updated = jdbc.sql("""
				UPDATE notification_templates SET title_i18n = CAST(:t AS jsonb), body_i18n = CAST(:b AS jsonb),
				  updated_at = :now, updated_by = :u WHERE code = :code
				""")
			.param("t", json.writeValueAsString(title))
			.param("b", json.writeValueAsString(body))
			.param("now", Timestamp.from(now))
			.param("u", userId)
			.param("code", code)
			.update();
		cache.clear();
		cluster.publish("hc_notification_templates", code);
		if (updated == 0) {
			throw com.hobbycenter.shared.web.ApiException.notFound("Template");
		}
	}

	private Map<String, String> map(String text) {
		return json.readValue(text, new TypeReference<Map<String, String>>() {
		});
	}

}
