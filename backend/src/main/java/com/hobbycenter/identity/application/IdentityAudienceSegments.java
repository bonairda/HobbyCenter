package com.hobbycenter.identity.application;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.audience.AudienceSegments;

/** Todas las cuentas, cuentas nuevas, sin actividad e idioma (ADR-091). */
@Component
class IdentityAudienceSegments implements AudienceSegments {

	private final JdbcClient jdbc;

	IdentityAudienceSegments(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<SegmentInfo> segments() {
		return List.of(
				new SegmentInfo("ALL", null, 10),
				new SegmentInfo("NEW_ACCOUNTS", null, 20),
				new SegmentInfo("INACTIVE", null, 30),
				new SegmentInfo("LANGUAGE", "LANGUAGE", 40));
	}

	@Override
	public Optional<Set<UUID>> members(String key, String param) {
		String base = "SELECT u.id FROM users u WHERE u.status = 'ACTIVE' AND u.deleted_at IS NULL";
		return switch (key) {
			case "ALL" -> Optional.of(ids(base, null));
			case "NEW_ACCOUNTS" -> Optional.of(ids(base + " AND u.created_at > now() - interval '30 days'", null));
			case "INACTIVE" -> Optional.of(ids(base + " AND coalesce(u.last_login_at, u.created_at) < now() - interval '30 days'", null));
			case "LANGUAGE" -> Optional.of(ids(base + " AND EXISTS (SELECT 1 FROM user_settings s WHERE s.user_id = u.id AND s.language = :p)",
					"en".equals(param) ? "en" : "es"));
			default -> Optional.empty();
		};
	}

	@Override
	public Optional<Boolean> contains(String key, String param, UUID userId) {
		return members(key, param).map(s -> s.contains(userId));
	}

	private Set<UUID> ids(String sql, String param) {
		var stmt = jdbc.sql(sql);
		if (param != null) {
			stmt = stmt.param("p", param);
		}
		return new HashSet<>(stmt.query(UUID.class).list());
	}

}
