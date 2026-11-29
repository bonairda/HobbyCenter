package com.hobbycenter.community.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminUserFacts;

/** Temas y mensajes en los foros (ficha de la persona en el panel, ADR-089). */
@Component
class CommunityAdminUserFacts implements AdminUserFacts {

	private final JdbcClient jdbc;

	CommunityAdminUserFacts(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminUserFact> facts(UUID userId) {
		return List.of(
			new AdminUserFact("topics", count("""
					SELECT count(*) FROM topics WHERE author_id = :u AND deleted_at IS NULL
					""", userId), "forum", null, 30),
			new AdminUserFact("posts", count("""
					SELECT count(*) FROM posts WHERE author_id = :u AND deleted_at IS NULL
					""", userId), "chat", null, 31));
	}

	private long count(String sql, UUID userId) {
		return jdbc.sql(sql).param("u", userId).query(Long.class).single();
	}

}
