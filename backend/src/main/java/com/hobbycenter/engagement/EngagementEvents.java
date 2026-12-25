package com.hobbycenter.engagement;

import java.util.Map;
import java.util.UUID;

/** Eventos de Engagement (los consumen Social y Notification). */
public final class EngagementEvents {

	private EngagementEvents() {
	}

	/**
	 * Reseña creada o editada.
	 * @param created es nueva (no una edición)
	 */
	public record ReviewPublished(UUID reviewId, UUID itemId, UUID hobbyId, UUID userId, int rating, boolean created) {
	}

	/** Reseña borrada por su autor o por moderación. */
	public record ReviewRemoved(UUID reviewId, UUID itemId, UUID userId) {
	}

	/** Alguien respondió a una reseña (aviso a su autor). */
	public record ReviewReplied(UUID reviewId, UUID replyId, UUID itemId, UUID reviewAuthorId, UUID replierId,
			String itemTitle) {
	}

	/**
	 * Logro desbloqueado.
	 * @param username del usuario, para enlazar a sus estadísticas
	 * @param name nombre localizado ({@code {"es", "en"}})
	 */
	public record AchievementUnlocked(UUID userId, String username, UUID achievementId, String code,
			Map<String, String> name, String icon, int points) {
	}

	/**
	 * Reto anual cumplido (ADR-102).
	 * @param metric COMPLETED, ADDED o SESSIONS
	 * @param hobby slug del hobby del reto (null = todos)
	 */
	public record GoalReached(UUID userId, UUID goalId, int year, String metric, int target, String hobby,
			java.util.Map<String, String> label) {
	}

}
