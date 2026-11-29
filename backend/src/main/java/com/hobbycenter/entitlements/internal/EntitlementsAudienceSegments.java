package com.hobbycenter.entitlements.internal;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.audience.AudienceSegments;

/** Quien paga una suscripción (ADR-091). */
@Component
class EntitlementsAudienceSegments implements AudienceSegments {

	private final JdbcClient jdbc;

	EntitlementsAudienceSegments(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<SegmentInfo> segments() {
		return List.of(
				new SegmentInfo("PREMIUM", null, 60));
	}

	@Override
	public Optional<Set<UUID>> members(String key, String param) {
		// Es a quién se dirige un mensaje, no una comprobación de acceso (ADR-006 sigue igual)
		return "PREMIUM".equals(key)
				? Optional.of(ids("SELECT user_id FROM user_subscriptions WHERE status = 'ACTIVE' AND provider IS NOT NULL", null))
				: Optional.empty();
	}

	@Override
	public Optional<Boolean> contains(String key, String param, UUID userId) {
		if (!"PREMIUM".equals(key)) {
			return Optional.empty();
		}
		return Optional.of(jdbc.sql("SELECT count(*) > 0 FROM user_subscriptions WHERE user_id = :u AND status = 'ACTIVE' AND provider IS NOT NULL")
			.param("u", userId)
			.query(Boolean.class)
			.single());
	}

	private Set<UUID> ids(String sql, String param) {
		var stmt = jdbc.sql(sql);
		if (param != null) {
			stmt = stmt.param("p", param);
		}
		return new HashSet<>(stmt.query(UUID.class).list());
	}

}
