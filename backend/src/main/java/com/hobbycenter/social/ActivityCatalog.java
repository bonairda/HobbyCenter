package com.hobbycenter.social;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Lectura de actividad para otros módulos: Moderation (reportes de actividades y
 * comentarios) y Dashboard (widget de actividad). Respeta la misma visibilidad que el
 * feed.
 */
public interface ActivityCatalog {

	/** Actividad visible para {@code viewer} (moderación ve cualquiera no borrada). */
	Optional<ActivityRef> activity(UUID activityId, UUID viewer);

	/** Comentario no borrado de una actividad visible para {@code viewer}. */
	Optional<CommentRef> comment(UUID commentId, UUID viewer);

	/** Últimas actividades de {@code actorId} que puede ver {@code viewer}. */
	List<ActivityEntry> recent(UUID actorId, UUID viewer, int limit);

	/** Borra una actividad (moderación de la plataforma desde un reporte). */
	void removeActivity(UUID activityId);

	/** Borra un comentario (moderación de la plataforma desde un reporte). */
	void removeComment(UUID commentId);

	/** @param label texto breve para listados (p.ej. «ana · Portal 2») */
	record ActivityRef(UUID id, UUID actorId, String label, UUID hobbyId) {
	}

	record CommentRef(UUID id, UUID activityId, UUID authorId, String excerpt) {
	}

	/**
	 * @param verb ADDED_TO_COLLECTION, ADDED_TO_WISHLIST, TRACKING_CHANGED, CREATED_LIST o FOLLOWED
	 * @param objectTitle título del item, nombre de la lista o usuario seguido
	 * @param hobby / itemId para enlazar al item (si lo hay)
	 */
	record ActivityEntry(UUID id, String verb, String objectTitle, String statusLabel, UUID itemId, String hobby,
			String coverUrl, Instant createdAt) {
	}

}
