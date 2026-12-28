package com.hobbycenter.collection.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.shared.web.ApiException;

/**
 * A quién ofrecer traer sus datos de otra web (ADR-352): por tipo de contenido (el anime y el manga van
 * cada uno por su lado), a quien ni los ha traído, ni ha dicho que no, ni tiene ya lo suyo apuntado.
 */
@Component
class ImportAnswers {

	/** Con esto apuntado, ya lo lleva aquí. */
	private static final int ALREADY_HERE = 10;

	/** Lo que las webs traen por separado. En los demás hobbies, traerlo una vez vale para todos sus tipos. */
	private static final Set<String> SEPARATE = Set.of("ANIME", "MANGA", "MOVIE", "SERIES");

	private final JdbcClient jdbc;

	private final HobbyCatalog catalog;

	private final HobbyRules rules;

	ImportAnswers(JdbcClient jdbc, HobbyCatalog catalog, HobbyRules rules) {
		this.jdbc = jdbc;
		this.catalog = catalog;
		this.rules = rules;
	}

	/** Códigos de los tipos de contenido que aún tiene sentido ofrecer. */
	List<String> pending(UUID userId, String hobby, String section) {
		List<ContentTypeSummary> types = types(hobby, section);
		if (types.isEmpty()) {
			return List.of();
		}
		Set<UUID> done = new HashSet<>(jdbc.sql("""
				SELECT content_type_id FROM import_answers WHERE user_id = :u
				UNION ALL
				SELECT content_type_id FROM user_items
				WHERE user_id = :u AND content_type_id IN (:types) AND deleted_at IS NULL
				GROUP BY content_type_id HAVING count(*) >= :enough
				""")
			.param("u", userId)
			.param("types", types.stream().map(ContentTypeSummary::id).toList())
			.param("enough", ALREADY_HERE)
			.query(UUID.class)
			.list());
		List<String> left = types.stream()
			.filter(t -> !done.contains(t.id()))
			.map(ContentTypeSummary::code)
			.toList();
		return left.size() < types.size() && left.stream().noneMatch(SEPARATE::contains) ? List.of() : left;
	}

	/** Todo el hobby, o su sección si es un tipo de contenido. */
	void answer(UUID userId, String hobby, String section) {
		answer(userId, types(hobby, section).stream().map(ContentTypeSummary::id).toList());
	}

	void answer(UUID userId, Collection<UUID> contentTypes) {
		for (UUID type : new HashSet<>(contentTypes)) {
			jdbc.sql("INSERT INTO import_answers (user_id, content_type_id) VALUES (:u, :t) ON CONFLICT DO NOTHING")
				.param("u", userId)
				.param("t", type)
				.update();
		}
	}

	private List<ContentTypeSummary> types(String hobby, String section) {
		UUID id = rules.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby")).id();
		List<ContentTypeSummary> all = catalog.publicContentTypes()
			.stream()
			.filter(t -> t.hobbyId().equals(id) && (t.collectible() || t.trackable()))
			.toList();
		List<ContentTypeSummary> separate = all.stream().filter(t -> SEPARATE.contains(t.code())).toList();
		if (!separate.isEmpty()) {
			all = separate;
		}
		List<ContentTypeSummary> own = all.stream().filter(t -> t.code().equals(section)).toList();
		return own.isEmpty() ? all : own;
	}

}
