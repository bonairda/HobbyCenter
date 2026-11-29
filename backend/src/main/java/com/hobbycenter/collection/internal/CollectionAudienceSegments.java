package com.hobbycenter.collection.internal;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.audience.AudienceSegments;

/** Quien sigue un hobby (ADR-091). */
@Component
class CollectionAudienceSegments implements AudienceSegments {

	private final JdbcClient jdbc;

	private final com.hobbycenter.configuration.HobbyCatalog catalog;

	CollectionAudienceSegments(JdbcClient jdbc, com.hobbycenter.configuration.HobbyCatalog catalog) {
		this.jdbc = jdbc;
		this.catalog = catalog;
	}

	@Override
	public List<SegmentInfo> segments() {
		return List.of(
				new SegmentInfo("HOBBY", "HOBBY", 50));
	}

	@Override
	public Optional<Set<UUID>> members(String key, String param) {
		if (!"HOBBY".equals(key)) {
			return Optional.empty();
		}
		return Optional.of(catalog.activeHobby(param == null ? "" : param)
			.map(h -> {
				var stmt = jdbc.sql("SELECT user_id FROM user_hobbies WHERE hobby_id = :h").param("h", h.id());
				return (Set<UUID>) new HashSet<>(stmt.query(UUID.class).list());
			})
			.orElse(Set.of()));
	}

	@Override
	public Optional<Boolean> contains(String key, String param, UUID userId) {
		return members(key, param).map(s -> s.contains(userId));
	}

	private Set<UUID> ids(String sql, String param) {
		var stmt = jdbc.sql(sql);
		if (param != null) {
			stmt = stmt.param("p", param);
		}
		return new HashSet<>(stmt.query(UUID.class).list());
	}

}
