package com.hobbycenter.community;

import java.util.List;
import java.util.UUID;

/** Eventos de Community (los consumen Notification y Social). */
public final class CommunityEvents {

	private CommunityEvents() {
	}

	/** Topic nuevo. {@code publicCommunity}: la comunidad es pública (va a la actividad). */
	public record TopicCreated(UUID topicId, UUID communityId, String communitySlug, String communityName,
			String title, UUID authorId, boolean publicCommunity) {
	}

	/** Respuesta en un topic: avisa al autor del topic y al del post citado (salvo si ya se les menciona). */
	public record PostReplied(UUID postId, UUID topicId, String title, String communitySlug, UUID authorId,
			UUID topicAuthorId, UUID quotedAuthorId, java.util.Set<UUID> mentionedIds) {
	}

	public record UserMentionedInPost(UUID mentionedUserId, UUID authorId, UUID postId, UUID topicId, String title,
			String communitySlug) {
	}

	/** Solicitud para entrar en una comunidad privada: avisa a quien la modera. */
	public record JoinRequested(UUID communityId, String communitySlug, String communityName, UUID userId,
			List<UUID> moderatorIds) {
	}

	public record JoinApproved(UUID communityId, String communitySlug, String communityName, UUID userId,
			UUID approvedBy) {
	}

}
