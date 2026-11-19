package com.hobbycenter.social;

import java.util.UUID;

/** Eventos de Social (los consume Notification). */
public final class SocialEvents {

	private SocialEvents() {
	}

	/** @param activityActorId dueño de la actividad comentada */
	public record ActivityCommented(UUID activityId, UUID activityActorId, UUID commentId, UUID authorId) {
	}

	public record ActivityReacted(UUID activityId, UUID activityActorId, UUID userId, String reaction) {
	}

	public record UserMentioned(UUID mentionedUserId, UUID authorId, UUID activityId, UUID commentId) {
	}

}
