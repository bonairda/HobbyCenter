package com.hobbycenter.content.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminUserFacts;

/** Items que ha propuesto (ficha de la persona en el panel, ADR-089). */
@Component
class ContentAdminUserFacts implements AdminUserFacts {

	private final JdbcClient jdbc;

	ContentAdminUserFacts(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminUserFact> facts(UUID userId) {
		return List.of(
			new AdminUserFact("proposals", count("""
					SELECT count(*) FROM items WHERE created_by = :u AND origin = 'USER' AND deleted_at IS NULL
					""", userId), "add_box", null, 20));
	}

	private long count(String sql, UUID userId) {
		return jdbc.sql(sql).param("u", userId).query(Long.class).single();
	}

}
