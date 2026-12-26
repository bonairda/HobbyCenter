package com.hobbycenter.social.internal;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.audience.AudienceSegments;

/** Quien hace cosas y no solo entra: tiene actividad en los últimos días (ADR-323). */
@Component
class SocialAudienceSegments implements AudienceSegments {

	private static final String KEY = "PARTICIPANTS";

	private final JdbcClient jdbc;

	SocialAudienceSegments(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<SegmentInfo> segments() {
		return List.of(new SegmentInfo(KEY, "DAYS", 27));
	}

	@Override
	public Optional<Set<UUID>> members(String key, String param) {
		return KEY.equals(key) ? Optional.of(new HashSet<>(
				jdbc.sql("SELECT DISTINCT actor_id FROM activities WHERE created_at > now() - make_interval(days => :days)")
					.param("days", days(param))
					.query(UUID.class)
					.list()))
				: Optional.empty();
	}

	@Override
	public Optional<Boolean> contains(String key, String param, UUID userId) {
		return KEY.equals(key) ? Optional.of(jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM activities WHERE actor_id = :u
				               AND created_at > now() - make_interval(days => :days))
				""").param("u", userId).param("days", days(param)).query(Boolean.class).single()) : Optional.empty();
	}

	private static int days(String param) {
		return "7".equals(param) ? 7 : "90".equals(param) ? 90 : 30;
	}

}
