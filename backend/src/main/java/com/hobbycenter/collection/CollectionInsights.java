package com.hobbycenter.collection;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Lectura agregada de la colección de un usuario para otros módulos (widgets de
 * Dashboard). Con {@code publicView} se excluyen los items marcados como privados y
 * los importes; quien llama decide antes si la sección es visible (ADR-038).
 */
public interface CollectionInsights {

	/** @param hobbyId null = todos los hobbies */
	Summary summary(UUID userId, UUID hobbyId, boolean publicView);

	/** Items según {@code kind}, como mucho {@code limit}. */
	List<Entry> entries(UUID userId, UUID hobbyId, Kind kind, String trackingStatus, int limit, boolean publicView);

	/** Recuento por estado de seguimiento, en el orden de estados del hobby. */
	List<StatusCount> statusCounts(UUID userId, UUID hobbyId, boolean publicView);

	/**
	 * Estados de seguimiento del hobby; con {@code hobbyId} null, los de todos los hobbies
	 * activos con seguimiento (sin repetir códigos). {@code count} es 0.
	 */
	List<StatusCount> trackingStates(UUID hobbyId);

	/** Hobbies activos que sigue el usuario. */
	List<FollowedHobby> followedHobbies(UUID userId);

	enum Kind {

		/** Con el estado de seguimiento indicado, los cambiados más recientemente primero. */
		TRACKING,
		/** En wishlist por prioridad. */
		WISHLIST,
		/** En colección, los añadidos más recientemente primero. */
		RECENT_COLLECTION

	}

	/** @param values importe en céntimos por moneda (vacío en vista pública) */
	record Summary(long collectionCount, long totalQuantity, long wishlistCount, long trackedCount,
			Map<String, Long> values, long hobbyCount) {
	}

	record Entry(UUID itemId, String title, String hobby, String contentType, String coverUrl, Integer wishlistPriority,
			String trackingStatus, Integer progressPercent, Instant since) {
	}

	record StatusCount(String code, Map<String, String> label, long count) {
	}

	record FollowedHobby(String slug, Map<String, String> name, String icon, String color) {
	}

}
