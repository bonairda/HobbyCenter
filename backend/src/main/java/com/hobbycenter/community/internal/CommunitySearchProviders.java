package com.hobbycenter.community.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.search.SearchProvider;

/** Comunidades y temas del foro que quien busca puede leer (públicas o de las que es miembro). */
final class CommunitySearchProviders {

	private CommunitySearchProviders() {
	}

	/** Comunidades visibles para {@code viewer}, como condición SQL sobre el alias {@code c}. */
	static final String READABLE = """
			c.deleted_at IS NULL AND (c.visibility = 'PUBLIC' OR EXISTS (
			  SELECT 1 FROM community_members m WHERE m.community_id = c.id AND m.user_id = :viewer AND m.status = 'ACTIVE'))""";

	static String like(String q) {
		return "%" + q.toLowerCase(java.util.Locale.ROOT).replace("%", "").replace("_", "") + "%";
	}

	@Component
	static class Communities implements SearchProvider {

		private final JdbcClient jdbc;

		Communities(JdbcClient jdbc) {
			this.jdbc = jdbc;
		}

		@Override
		public String type() {
			return "COMMUNITY";
		}

		@Override
		public List<SearchHit> search(String query, UUID viewer, int limit) {
			return jdbc.sql("SELECT c.slug, c.name, c.member_count, c.avatar_file_id FROM communities c WHERE " + READABLE
					+ " AND hc_unaccent(lower(c.name)) LIKE hc_unaccent(:q) ORDER BY c.member_count DESC, c.name LIMIT :limit")
				.param("viewer", viewer == null ? new UUID(0, 0) : viewer)
				.param("q", like(query))
				.param("limit", limit)
				.query((rs, n) -> new SearchHit(rs.getString("slug"), rs.getString("name"),
						String.valueOf(rs.getInt("member_count")),
						FileCatalog.thumbUrl(rs.getObject("avatar_file_id", UUID.class)), "groups",
						"/c/" + rs.getString("slug")))
				.list();
		}

	}

	@Component
	static class Topics implements SearchProvider {

		private final JdbcClient jdbc;

		Topics(JdbcClient jdbc) {
			this.jdbc = jdbc;
		}

		@Override
		public String type() {
			return "TOPIC";
		}

		@Override
		public List<SearchHit> search(String query, UUID viewer, int limit) {
			return jdbc.sql("""
					SELECT t.id, t.title, c.slug, c.name FROM topics t JOIN communities c ON c.id = t.community_id
					WHERE t.deleted_at IS NULL""" + " AND " + READABLE + """
					  AND hc_unaccent(lower(t.title)) LIKE hc_unaccent(:q)
					ORDER BY t.last_post_at DESC LIMIT :limit
					""")
				.param("viewer", viewer == null ? new UUID(0, 0) : viewer)
				.param("q", like(query))
				.param("limit", limit)
				.query((rs, n) -> new SearchHit(rs.getObject("id", UUID.class).toString(), rs.getString("title"),
						rs.getString("name"), null, "forum", "/c/" + rs.getString("slug") + "/t/" + rs.getObject("id", UUID.class)))
				.list();
		}

	}

}
