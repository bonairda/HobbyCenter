package com.hobbycenter.engagement.internal;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.shared.profile.AvatarFrames;

/**
 * Un marco se consigue con el logro que lo da ({@code achievements.frame}, ADR-314) o con la feature que los
 * da todos (ADR-319).
 */
@Component
class AchievementFrames implements AvatarFrames {

	private static final String ALL_FRAMES = "profile.all_frames";

	private final JdbcClient jdbc;

	private final EntitlementService entitlements;

	AchievementFrames(JdbcClient jdbc, EntitlementService entitlements) {
		this.jdbc = jdbc;
		this.entitlements = entitlements;
	}

	@Override
	public boolean unlocked(UUID userId, String frame) {
		return entitlements.has(userId, ALL_FRAMES) || jdbc.sql("""
				SELECT count(*) > 0 FROM user_achievements u JOIN achievements a ON a.id = u.achievement_id
				WHERE u.user_id = :u AND a.frame = :f
				""").param("u", userId).param("f", frame).query(Boolean.class).single();
	}

}
