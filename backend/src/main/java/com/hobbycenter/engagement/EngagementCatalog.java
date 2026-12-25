package com.hobbycenter.engagement;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Lectura de Engagement para otros módulos: Moderation (reseñas) y Dashboard (widget de logros). */
public interface EngagementCatalog {

	/** Reseña no borrada. */
	Optional<ReviewRef> review(UUID reviewId);

	/** Borra una reseña (moderación de la plataforma desde un reporte); false si no existía. */
	boolean removeReview(UUID reviewId);

	/** Últimos logros desbloqueados por el usuario (solo de logros activos). */
	List<UnlockedAchievement> recentAchievements(UUID userId, int limit);

	/** Retos del año en curso de la persona, con su progreso (widget «Mis retos», ADR-102). */
	List<GoalSummary> currentGoals(UUID userId);

	/**
	 * @param hobbyName nombre i18n del hobby; null si el reto es de todos
	 * @param label el reto con todas sus palabras (i18n); null en los genéricos
	 */
	record GoalSummary(String metric, Map<String, String> label, String hobby, Map<String, String> hobbyName, int target, long progress,
			java.time.Instant reachedAt) {
	}

	/** @param path ruta de la web a la reseña (ficha del item con ancla) */
	record ReviewRef(UUID id, UUID itemId, UUID authorId, String excerpt, String path) {
	}

	record UnlockedAchievement(String code, Map<String, String> name, String icon, int points, Instant unlockedAt) {
	}

}
