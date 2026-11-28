package com.hobbycenter.community.internal;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.digest.DigestSource;

/** Temas nuevos en las comunidades de las que la persona es miembro (ADR-083). */
@Component
class CommunityDigestSource implements DigestSource {

	private static final String FROM = """
			FROM topics t JOIN communities c ON c.id = t.community_id
			WHERE t.deleted_at IS NULL AND c.deleted_at IS NULL AND t.created_at > :since AND t.author_id <> :u
			  AND EXISTS (SELECT 1 FROM community_members m
			              WHERE m.community_id = c.id AND m.user_id = :u AND m.status = 'ACTIVE')
			""";

	private final JdbcClient jdbc;

	CommunityDigestSource(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public int order() {
		return 10;
	}

	@Override
	public Optional<DigestSection> section(UUID userId, Instant since, String language, int limit) {
		int total = jdbc.sql("SELECT count(*) " + FROM)
			.param("u", userId)
			.param("since", Timestamp.from(since))
			.query(Integer.class)
			.single();
		if (total == 0) {
			return Optional.empty();
		}
		List<DigestEntry> entries = jdbc.sql("SELECT t.id, t.title, c.slug, c.name " + FROM
				+ " ORDER BY t.created_at DESC LIMIT :limit")
			.param("u", userId)
			.param("since", Timestamp.from(since))
			.param("limit", limit)
			.query((rs, n) -> new DigestEntry(rs.getString("title"), rs.getString("name"),
					"/c/" + rs.getString("slug") + "/t/" + rs.getObject("id", UUID.class)))
			.list();
		return Optional.of(new DigestSection("COMMUNITIES",
				"en".equals(language) ? "New topics in your communities" : "Temas nuevos en tus comunidades", entries,
				total));
	}

}
