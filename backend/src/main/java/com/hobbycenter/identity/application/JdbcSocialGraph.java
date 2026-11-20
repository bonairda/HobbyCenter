package com.hobbycenter.identity.application;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.SocialGraph;

/** Lecturas del grafo social (follows, friendships, user_blocks). */
@Component
class JdbcSocialGraph implements SocialGraph {

	private final JdbcClient jdbc;

	JdbcSocialGraph(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Set<UUID> following(UUID userId) {
		return new HashSet<>(jdbc.sql("SELECT followee_id FROM follows WHERE follower_id = :u")
			.param("u", userId)
			.query(UUID.class)
			.list());
	}

	@Override
	public Set<UUID> friends(UUID userId) {
		return new HashSet<>(jdbc.sql("""
				SELECT CASE WHEN requester_id = :u THEN addressee_id ELSE requester_id END
				FROM friendships WHERE status = 'ACCEPTED' AND (requester_id = :u OR addressee_id = :u)
				""").param("u", userId).query(UUID.class).list());
	}

	@Override
	public boolean areFriends(UUID a, UUID b) {
		return jdbc.sql("""
				SELECT count(*) > 0 FROM friendships WHERE status = 'ACCEPTED'
				  AND ((requester_id = :a AND addressee_id = :b) OR (requester_id = :b AND addressee_id = :a))
				""").param("a", a).param("b", b).query(Boolean.class).single();
	}

	@Override
	public boolean blocked(UUID a, UUID b) {
		return jdbc.sql("""
				SELECT count(*) > 0 FROM user_blocks
				WHERE (blocker_id = :a AND blocked_id = :b) OR (blocker_id = :b AND blocked_id = :a)
				""").param("a", a).param("b", b).query(Boolean.class).single();
	}

	@Override
	public Set<UUID> blockedEitherWay(UUID userId) {
		return new HashSet<>(jdbc.sql("""
				SELECT blocked_id FROM user_blocks WHERE blocker_id = :u
				UNION SELECT blocker_id FROM user_blocks WHERE blocked_id = :u
				""").param("u", userId).query(UUID.class).list());
	}

	boolean follows(UUID follower, UUID followee) {
		return jdbc.sql("SELECT count(*) > 0 FROM follows WHERE follower_id = :a AND followee_id = :b")
			.param("a", follower)
			.param("b", followee)
			.query(Boolean.class)
			.single();
	}

	boolean blocks(UUID blocker, UUID blocked) {
		return jdbc.sql("SELECT count(*) > 0 FROM user_blocks WHERE blocker_id = :a AND blocked_id = :b")
			.param("a", blocker)
			.param("b", blocked)
			.query(Boolean.class)
			.single();
	}

}
