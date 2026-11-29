package com.hobbycenter.shops.internal;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.audience.AudienceSegments;

/** Equipos de tienda (ADR-091). */
@Component
class ShopsAudienceSegments implements AudienceSegments {

	private final JdbcClient jdbc;

	ShopsAudienceSegments(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<SegmentInfo> segments() {
		return List.of(
				new SegmentInfo("SHOP_TEAM", null, 70));
	}

	@Override
	public Optional<Set<UUID>> members(String key, String param) {
		return "SHOP_TEAM".equals(key)
				? Optional.of(ids("SELECT DISTINCT m.user_id FROM shop_members m JOIN shops s ON s.id = m.shop_id WHERE s.status = 'ACTIVE'", null))
				: Optional.empty();
	}

	@Override
	public Optional<Boolean> contains(String key, String param, UUID userId) {
		if (!"SHOP_TEAM".equals(key)) {
			return Optional.empty();
		}
		return Optional.of(jdbc.sql("SELECT count(*) > 0 FROM shop_members m JOIN shops s ON s.id = m.shop_id WHERE m.user_id = :u AND s.status = 'ACTIVE'")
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
