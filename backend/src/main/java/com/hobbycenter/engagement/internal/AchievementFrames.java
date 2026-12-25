package com.hobbycenter.engagement.internal;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.profile.AvatarFrames;

/** Un marco se consigue con el logro que lo da ({@code achievements.frame}, ADR-314). */
@Component
class AchievementFrames implements AvatarFrames {

	private final JdbcClient jdbc;

	AchievementFrames(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public boolean unlocked(UUID userId, String frame) {
		return jdbc.sql("""
				SELECT count(*) > 0 FROM user_achievements u JOIN achievements a ON a.id = u.achievement_id
				WHERE u.user_id = :u AND a.frame = :f
				""").param("u", userId).param("f", frame).query(Boolean.class).single();
	}

}
