package com.hobbycenter.community.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;

/**
 * Datos personales de Community (ADR-047): exportación de membresías, topics y posts, y
 * al anonimizar una cuenta: se borran sus posts y topics (el texto deja de verse), se
 * quita de las comunidades y las que era dueño pasan al moderador o miembro más antiguo
 * (sin nadie más, la comunidad se borra).
 */
@Component
class CommunityPersonalData implements PersonalDataContributor {

	private final JdbcClient jdbc;

	private final Clock clock;

	CommunityPersonalData(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@Override
	public String section() {
		return "communities";
	}

	@Override
	public Object export(UUID userId) {
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("memberships", jdbc.sql("""
				SELECT c.slug, c.name, m.role, m.status, m.joined_at FROM community_members m
				JOIN communities c ON c.id = m.community_id WHERE m.user_id = :u ORDER BY m.joined_at
				""").param("u", userId).query().listOfRows());
		data.put("topics", jdbc.sql("SELECT id, title, created_at FROM topics WHERE author_id = :u AND deleted_at IS NULL ORDER BY created_at")
			.param("u", userId)
			.query()
			.listOfRows());
		data.put("posts", jdbc.sql("SELECT id, topic_id, body, created_at, edited_at FROM posts WHERE author_id = :u AND deleted_at IS NULL ORDER BY created_at")
			.param("u", userId)
			.query()
			.listOfRows());
		return data;
	}

	@ApplicationModuleListener
	void on(UserAnonymized e) {
		UUID u = e.userId();
		Timestamp now = Timestamp.from(clock.instant());
		// Sus votos se retiran y la puntuación de lo que votó se recalcula
		jdbc.sql("DELETE FROM post_votes WHERE user_id = :u").param("u", u).update();
		jdbc.sql("UPDATE posts p SET score = coalesce((SELECT sum(value) FROM post_votes v WHERE v.post_id = p.id), 0) WHERE p.score <> 0").update();
		jdbc.sql("UPDATE topics t SET score = coalesce((SELECT p.score FROM posts p WHERE p.topic_id = t.id ORDER BY p.id LIMIT 1), 0) WHERE t.score <> 0").update();
		jdbc.sql("UPDATE posts SET deleted_at = :now, body = '[eliminado]' WHERE author_id = :u").param("u", u).param("now", now).update();
		jdbc.sql("UPDATE topics SET deleted_at = :now WHERE author_id = :u AND post_count <= 1 AND deleted_at IS NULL")
			.param("u", u)
			.param("now", now)
			.update();
		List<UUID> owned = jdbc.sql("SELECT id FROM communities WHERE owner_id = :u AND deleted_at IS NULL")
			.param("u", u)
			.query(UUID.class)
			.list();
		for (UUID communityId : owned) {
			Optional<UUID> heir = jdbc.sql("""
					SELECT user_id FROM community_members WHERE community_id = :c AND user_id <> :u AND status = 'ACTIVE'
					ORDER BY CASE role WHEN 'MODERATOR' THEN 0 ELSE 1 END, joined_at LIMIT 1
					""").param("c", communityId).param("u", u).query(UUID.class).optional();
			if (heir.isPresent()) {
				jdbc.sql("UPDATE communities SET owner_id = :h WHERE id = :c").param("h", heir.get()).param("c", communityId).update();
				jdbc.sql("UPDATE community_members SET role = 'OWNER' WHERE community_id = :c AND user_id = :h")
					.param("c", communityId)
					.param("h", heir.get())
					.update();
			}
			else {
				jdbc.sql("UPDATE communities SET deleted_at = :now WHERE id = :c").param("c", communityId).param("now", now).update();
			}
		}
		jdbc.sql("DELETE FROM community_members WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM community_topic_reads WHERE user_id = :u").param("u", u).update();
		jdbc.sql("""
				UPDATE communities c SET member_count = (SELECT count(*) FROM community_members m
				  WHERE m.community_id = c.id AND m.status = 'ACTIVE')
				WHERE c.id IN (SELECT community_id FROM community_members) OR c.owner_id = :u
				""").param("u", u).update();
	}

}
