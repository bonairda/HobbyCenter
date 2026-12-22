package com.hobbycenter.community.internal;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.community.CommunityCatalog;
import com.hobbycenter.community.internal.CommunityService.Community;
import com.hobbycenter.community.internal.CommunityService.Post;
import com.hobbycenter.community.internal.CommunityService.Topic;
import com.hobbycenter.files.FileCatalog;

/** Implementación de {@link CommunityCatalog} (sin excepciones: la usan otros módulos). */
@Service
@Transactional(readOnly = true)
class CommunityCatalogService implements CommunityCatalog {

	private final CommunityService service;

	private final JdbcClient jdbc;

	CommunityCatalogService(CommunityService service, JdbcClient jdbc) {
		this.service = service;
		this.jdbc = jdbc;
	}

	@Override
	public Optional<PostRef> post(UUID postId, UUID viewer) {
		return service.postForViewer(postId, viewer).map(row -> {
			Post p = (Post) row[0];
			Topic t = (Topic) row[1];
			Community c = (Community) row[2];
			String body = p.body();
			return new PostRef(p.id(), t.id(), p.authorId(), body.length() > 120 ? body.substring(0, 117) + "…" : body,
					"/c/" + c.slug() + "/t/" + t.id() + "#post-" + p.id(), c.hobbyId());
		});
	}

	@Override
	public Map<UUID, TopicRef> publicTopics(Collection<UUID> topicIds) {
		Map<UUID, TopicRef> result = new HashMap<>();
		if (topicIds.isEmpty()) {
			return result;
		}
		jdbc.sql("""
				SELECT t.id, t.title, c.slug, c.name FROM topics t JOIN communities c ON c.id = t.community_id
				WHERE t.id IN (:ids) AND t.deleted_at IS NULL AND c.deleted_at IS NULL AND c.visibility = 'PUBLIC'
				""")
			.param("ids", topicIds)
			.query((rs, n) -> result.put(rs.getObject("id", UUID.class), new TopicRef(rs.getObject("id", UUID.class),
					rs.getString("title"), rs.getString("slug"), rs.getString("name"))))
			.list();
		return result;
	}

	@Override
	@Transactional
	public boolean removePost(UUID postId) {
		return service.removePost(postId);
	}

	@Override
	public long postCount(UUID userId) {
		return jdbc.sql("""
				SELECT count(*) FROM posts p JOIN topics t ON t.id = p.topic_id
				WHERE p.author_id = :u AND p.deleted_at IS NULL AND t.deleted_at IS NULL
				""").param("u", userId).query(Long.class).single();
	}

	@Override
	public List<CommunityEntry> memberships(UUID userId, UUID hobbyId, String section, boolean includePrivate, int limit) {
		return jdbc.sql("""
				SELECT c.slug, c.name, c.visibility, c.member_count, m.role, c.avatar_file_id,
				  (SELECT max(t.last_post_at) FROM topics t WHERE t.community_id = c.id AND t.deleted_at IS NULL) AS last_post
				FROM communities c JOIN community_members m ON m.community_id = c.id
				WHERE m.user_id = :u AND m.status = 'ACTIVE' AND c.deleted_at IS NULL
				  AND (:all OR c.visibility = 'PUBLIC')
				  AND (CAST(:hobby AS uuid) IS NULL OR c.hobby_id = CAST(:hobby AS uuid))
				  AND (CAST(:section AS text) IS NULL OR c.section = :section)
				ORDER BY last_post DESC NULLS LAST, c.name
				LIMIT :limit
				""")
			.param("u", userId)
			.param("all", includePrivate)
			.param("hobby", hobbyId)
			.param("section", section)
			.param("limit", Math.clamp(limit, 1, 1000))
			.query((rs, n) -> new CommunityEntry(rs.getString("slug"), rs.getString("name"), rs.getString("visibility"),
					rs.getInt("member_count"), rs.getString("role"),
					FileCatalog.thumbUrl(rs.getObject("avatar_file_id", UUID.class)),
					rs.getTimestamp("last_post") == null ? null : rs.getTimestamp("last_post").toInstant()))
			.list();
	}

}
