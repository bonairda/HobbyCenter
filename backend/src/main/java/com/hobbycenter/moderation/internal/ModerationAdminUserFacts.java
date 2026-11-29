package com.hobbycenter.moderation.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminUserFacts;

/** Reportes (ficha de la persona en el panel, ADR-089). */
@Component
class ModerationAdminUserFacts implements AdminUserFacts {

	private final JdbcClient jdbc;

	ModerationAdminUserFacts(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminUserFact> facts(UUID userId) {
		return List.of(
			new AdminUserFact("reportsMade", count("""
					SELECT count(*) FROM reports WHERE reporter_id = :u
					""", userId), "outlined_flag", null, 70),
			new AdminUserFact("reportsAgainst", count("""
					SELECT count(*) FROM reports WHERE target_type = 'USER' AND target_id = :u
					""", userId), "flag", null, 71));
	}

	private long count(String sql, UUID userId) {
		return jdbc.sql(sql).param("u", userId).query(Long.class).single();
	}

}
