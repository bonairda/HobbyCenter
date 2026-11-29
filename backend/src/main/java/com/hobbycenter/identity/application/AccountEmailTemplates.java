package com.hobbycenter.identity.application;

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
import com.hobbycenter.shared.web.ApiException;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Textos editables de los emails de cuenta (verificación y recuperación de contraseña) en
 * {@code account_email_templates}. Marcador {@code {username}}. Son de Identity: Notification
 * tiene sus propias plantillas y depende de Identity (no al revés).
 */
@Repository
public class AccountEmailTemplates {

	public static final String VERIFY_EMAIL = "VERIFY_EMAIL";

	public static final String PASSWORD_RESET = "PASSWORD_RESET";

	/** Aviso de inicio de sesión desde un dispositivo nuevo (marcador extra {@code {device}}). */
	public static final String NEW_SIGN_IN = "NEW_SIGN_IN";

	/** Partes de un email; cada una con sus textos {es, en}. */
	public record Template(String code, Map<String, String> subject, Map<String, String> intro,
			Map<String, String> button, Map<String, String> outro, Instant updatedAt) {

		String subject(String language, String username) {
			return fill(subject, language, username);
		}

		String intro(String language, String username) {
			return fill(intro, language, username);
		}

		String button(String language) {
			return fill(button, language, "");
		}

		String outro(String language, String username) {
			return fill(outro, language, username);
		}

		private static String fill(Map<String, String> texts, String language, String username) {
			String text = I18n.resolve(texts, Locale.forLanguageTag(language == null ? "es" : language));
			return (text == null ? "" : text).replace("{username}", username == null ? "" : username);
		}

	}

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final Map<String, Template> cache = new ConcurrentHashMap<>();

	private final ClusterEvents cluster;

	AccountEmailTemplates(JdbcClient jdbc, JsonMapper json, ClusterEvents cluster) {
		this.jdbc = jdbc;
		this.json = json;
		this.cluster = cluster;
		cluster.subscribe("hc_account_emails", payload -> cache.clear());
	}

	public List<Template> all() {
		return jdbc.sql("""
				SELECT code, subject_i18n::text AS subject, intro_i18n::text AS intro, button_i18n::text AS button,
				       outro_i18n::text AS outro, updated_at
				FROM account_email_templates ORDER BY code
				""")
			.query((rs, n) -> new Template(rs.getString("code"), map(rs.getString("subject")), map(rs.getString("intro")),
					map(rs.getString("button")), map(rs.getString("outro")), rs.getTimestamp("updated_at").toInstant()))
			.list();
	}

	public Optional<Template> find(String code) {
		if (cache.isEmpty()) {
			all().forEach(t -> cache.put(t.code(), t));
		}
		return Optional.ofNullable(cache.get(code));
	}

	/** Cada parte debe tener texto en español; longitudes: asunto 200, botón 60, textos 1000. */
	public Template update(String code, Map<String, String> subject, Map<String, String> intro,
			Map<String, String> button, Map<String, String> outro, UUID userId, Instant now) {
		check("subject", subject, 200);
		check("intro", intro, 1000);
		check("button", button, 60);
		check("outro", outro, 1000);
		int updated = jdbc.sql("""
				UPDATE account_email_templates SET subject_i18n = CAST(:s AS jsonb), intro_i18n = CAST(:i AS jsonb),
				  button_i18n = CAST(:b AS jsonb), outro_i18n = CAST(:o AS jsonb), updated_at = :now, updated_by = :u
				WHERE code = :code
				""")
			.param("s", json.writeValueAsString(subject))
			.param("i", json.writeValueAsString(intro))
			.param("b", json.writeValueAsString(button))
			.param("o", json.writeValueAsString(outro))
			.param("now", Timestamp.from(now))
			.param("u", userId)
			.param("code", code)
			.update();
		cache.clear();
		cluster.publish("hc_account_emails", code);
		if (updated == 0) {
			throw ApiException.notFound("Template");
		}
		return find(code).orElseThrow();
	}

	private static void check(String field, Map<String, String> texts, int max) {
		if (texts == null || texts.get("es") == null || texts.get("es").isBlank()) {
			throw ApiException.badRequest("validation", field + ": Spanish text required");
		}
		if (texts.keySet().stream().anyMatch(k -> !k.equals("es") && !k.equals("en"))
				|| texts.values().stream().anyMatch(v -> v != null && v.length() > max)) {
			throw ApiException.badRequest("validation", field + ": languages es/en, maximum " + max + " characters");
		}
	}

	private Map<String, String> map(String text) {
		return json.readValue(text, new TypeReference<Map<String, String>>() {
		});
	}

}
