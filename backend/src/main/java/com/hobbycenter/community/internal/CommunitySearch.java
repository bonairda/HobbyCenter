package com.hobbycenter.community.internal;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.hobbycenter.community.internal.CommunityDtos.CommunitySearchHitView;
import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.web.ApiException;

/**
 * Búsqueda dentro de una comunidad (temas y mensajes, ADR-079), separada de
 * {@link CommunityService}, que decide quién puede leerla.
 */
@Service
class CommunitySearch {

	private final JdbcClient jdbc;

	private final SocialGraph graph;

	private final UserDirectory users;

	private final CommunityService communities;

	CommunitySearch(JdbcClient jdbc, SocialGraph graph, UserDirectory users, CommunityService communities) {
		this.jdbc = jdbc;
		this.graph = graph;
		this.users = users;
		this.communities = communities;
	}

	/**
	 * Busca en títulos y textos de los topics de la comunidad (posts no borrados, sin
	 * autores con bloqueo); un resultado por topic, los más recientes primero. Si coincide
	 * el título, el resultado es el post inicial.
	 */
	@Transactional(readOnly = true)
	List<CommunitySearchHitView> searchPosts(String slug, UUID viewer, String q) {
		CommunityService.Access access = communities.read(communities.community(slug), viewer);
		String text = q == null ? "" : q.strip();
		if (text.length() < 2 || text.length() > 100) {
			throw ApiException.badRequest("validation", "q: 2-100 characters");
		}
		String like = SearchText.tsQuery(text);
		if (like == null) {
			return List.of();
		}
		record Hit(UUID topicId, String title, String forum, UUID postId, String body, UUID authorId, Instant createdAt) {
		}
		List<Hit> hits = jdbc.sql("""
				SELECT DISTINCT ON (p.topic_id) p.topic_id, t.title, f.name AS forum, p.id, p.body, p.author_id, p.created_at
				FROM posts p JOIN topics t ON t.id = p.topic_id JOIN forums f ON f.id = t.forum_id
				WHERE t.community_id = :c AND t.deleted_at IS NULL AND f.deleted_at IS NULL AND p.deleted_at IS NULL
				  AND (p.search_vector @@ to_tsquery('simple', hc_unaccent(:q))
				    OR (t.search_vector @@ to_tsquery('simple', hc_unaccent(:q)) AND p.id = (SELECT p2.id FROM posts p2 WHERE p2.topic_id = t.id ORDER BY p2.id LIMIT 1)))
				ORDER BY p.topic_id, p.id
				LIMIT 200
				""")
			.param("c", access.community().id())
			.param("q", like)
			.query((rs, n) -> new Hit(rs.getObject("topic_id", UUID.class), rs.getString("title"), rs.getString("forum"),
					rs.getObject("id", UUID.class), rs.getString("body"), rs.getObject("author_id", UUID.class),
					rs.getTimestamp("created_at").toInstant()))
			.list();
		Set<UUID> blocked = viewer == null ? Set.of() : graph.blockedEitherWay(viewer);
		List<Hit> visible = hits.stream()
			.filter(h -> !blocked.contains(h.authorId()))
			.sorted(java.util.Comparator.comparing(Hit::createdAt).reversed())
			.limit(30)
			.toList();
		Map<UUID, PublicUser> people = users.byIds(visible.stream().map(Hit::authorId).toList());
		return visible.stream()
			.map(h -> new CommunitySearchHitView(h.topicId(), h.title(), h.forum(), h.postId(), excerpt(h.body(), text),
					communities.userRef(people.get(h.authorId())), h.createdAt()))
			.toList();
	}

	/** Fragmento del texto alrededor de la primera coincidencia. */
	static String excerpt(String text, String q) {
		String body = Spoilers.hide(text);
		int at = body.toLowerCase(Locale.ROOT).indexOf(q.toLowerCase(Locale.ROOT));
		int from = at < 0 ? 0 : Math.max(0, at - 60);
		int to = Math.min(body.length(), from + 160);
		return (from > 0 ? "…" : "") + body.substring(from, to).replaceAll("\\s+", " ") + (to < body.length() ? "…" : "");
	}

}
