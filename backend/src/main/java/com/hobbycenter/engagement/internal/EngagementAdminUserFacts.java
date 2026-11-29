package com.hobbycenter.engagement.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminUserFacts;

/** Reseñas (ficha de la persona en el panel, ADR-089). */
@Component
class EngagementAdminUserFacts implements AdminUserFacts {

	private final JdbcClient jdbc;

	EngagementAdminUserFacts(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminUserFact> facts(UUID userId) {
		return List.of(
			new AdminUserFact("reviews", count("""
					SELECT count(*) FROM item_reviews WHERE user_id = :u
					""", userId), "reviews", null, 40));
	}

	private long count(String sql, UUID userId) {
		return jdbc.sql(sql).param("u", userId).query(Long.class).single();
	}

}
