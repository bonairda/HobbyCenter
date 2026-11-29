package com.hobbycenter.collection.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminUserFacts;

/** Items en su colección (ficha de la persona en el panel, ADR-089). */
@Component
class CollectionAdminUserFacts implements AdminUserFacts {

	private final JdbcClient jdbc;

	CollectionAdminUserFacts(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminUserFact> facts(UUID userId) {
		return List.of(
			new AdminUserFact("collection", count("""
					SELECT count(*) FROM user_items WHERE user_id = :u AND in_collection AND deleted_at IS NULL
					""", userId), "collections_bookmark", "/u/:username", 10));
	}

	private long count(String sql, UUID userId) {
		return jdbc.sql(sql).param("u", userId).query(Long.class).single();
	}

}
