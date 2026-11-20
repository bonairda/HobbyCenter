package com.hobbycenter.community.internal;

import java.util.Collection;
import java.util.HashMap;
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
					"/c/" + c.slug() + "/t/" + t.id() + "#post-" + p.id());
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

}
