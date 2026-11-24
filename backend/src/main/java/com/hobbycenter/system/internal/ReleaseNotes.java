package com.hobbycenter.system.internal;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Novedades por versión (ADR-060): cada versión publicada tiene fecha, título y una lista de
 * cambios (nuevo, mejora, corrección, seguridad) en español e inglés. La web muestra siempre
 * la última por defecto y deja elegir cualquier otra.
 */
@Service
@Transactional(readOnly = true)
class ReleaseNotes {

	static final Set<String> TYPES = Set.of("NEW", "IMPROVED", "FIXED", "SECURITY");

	private static final String VERSION = "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}";

	private static final TypeReference<List<Change>> CHANGES = new TypeReference<>() {
	};

	private static final TypeReference<Map<String, String>> TEXTS = new TypeReference<>() {
	};

	private final JdbcClient jdbc;

	private final JsonMapper json;

	private final Clock clock;

	ReleaseNotes(JdbcClient jdbc, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.json = json;
		this.clock = clock;
	}

	/** Un cambio: tipo y texto por idioma. */
	record Change(String type, Map<String, String> text) {
	}

	record Release(String version, LocalDate releasedOn, Map<String, String> title, List<Change> changes,
			boolean published) {
	}

	/** Versiones publicadas, de la más reciente a la más antigua. */
	List<Release> published() {
		return all().stream().filter(Release::published).toList();
	}

	/** Todas (administración), de la más reciente a la más antigua. */
	List<Release> all() {
		return jdbc.sql("SELECT version, released_on, title_i18n, changes, published FROM releases")
			.query((rs, i) -> new Release(rs.getString("version"), rs.getObject("released_on", LocalDate.class),
					json.readValue(rs.getString("title_i18n"), TEXTS), json.readValue(rs.getString("changes"), CHANGES),
					rs.getBoolean("published")))
			.list()
			.stream()
			.sorted(Comparator.comparing((Release r) -> sortKey(r.version())).reversed())
			.toList();
	}

	Release publishedVersion(String version) {
		return published().stream()
			.filter(r -> r.version().equals(version))
			.findFirst()
			.orElseThrow(() -> ApiException.notFound("Release"));
	}

	Release latest() {
		return published().stream().findFirst().orElseThrow(() -> ApiException.notFound("Release"));
	}

	@Transactional
	Release save(String version, LocalDate releasedOn, Map<String, String> title, List<Change> changes,
			boolean published, UUID userId) {
		if (version == null || !version.matches(VERSION)) {
			throw ApiException.badRequest("validation", "version: MAJOR.MINOR.PATCH");
		}
		if (releasedOn == null) {
			throw ApiException.badRequest("validation", "releasedOn: required");
		}
		Map<String, String> cleanTitle = I18n.validate("title", title, true);
		maxLength("title", cleanTitle, 120);
		if (changes == null || changes.isEmpty() || changes.size() > 50) {
			throw ApiException.badRequest("validation", "changes: 1-50");
		}
		List<Change> cleanChanges = new ArrayList<>();
		for (Change c : changes) {
			if (c == null || !TYPES.contains(c.type())) {
				throw ApiException.badRequest("validation", "changes.type: " + TYPES);
			}
			Map<String, String> text = I18n.validate("changes.text", c.text(), true);
			maxLength("changes.text", text, 500);
			cleanChanges.add(new Change(c.type(), text));
		}
		jdbc.sql("""
				INSERT INTO releases (version, released_on, title_i18n, changes, published, updated_at, updated_by)
				VALUES (:version, :on, CAST(:title AS jsonb), CAST(:changes AS jsonb), :published, :now, :user)
				ON CONFLICT (version) DO UPDATE SET released_on = EXCLUDED.released_on, title_i18n = EXCLUDED.title_i18n,
				  changes = EXCLUDED.changes, published = EXCLUDED.published, updated_at = EXCLUDED.updated_at,
				  updated_by = EXCLUDED.updated_by
				""")
			.param("version", version)
			.param("on", releasedOn)
			.param("title", json.writeValueAsString(cleanTitle))
			.param("changes", json.writeValueAsString(cleanChanges))
			.param("published", published)
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.param("user", userId)
			.update();
		return new Release(version, releasedOn, cleanTitle, cleanChanges, published);
	}

	@Transactional
	void delete(String version) {
		if (jdbc.sql("DELETE FROM releases WHERE version = :v").param("v", version).update() == 0) {
			throw ApiException.notFound("Release");
		}
	}

	private static void maxLength(String field, Map<String, String> texts, int max) {
		if (texts.values().stream().anyMatch(t -> t.length() > max)) {
			throw ApiException.badRequest("validation", field + ": max " + max + " characters");
		}
	}

	/** Clave ordenable de una versión MAJOR.MINOR.PATCH. */
	static long sortKey(String version) {
		String[] p = version.split("\\.");
		return Long.parseLong(p[0]) * 1_000_000L + Long.parseLong(p[1]) * 1_000L + Long.parseLong(p[2]);
	}

}
