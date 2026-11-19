package com.hobbycenter.collection;

import java.util.UUID;

/** Eventos de dominio de Collection (los consumirán Activity y Engagement, Fases 8 y 12). */
public final class CollectionEvents {

	private CollectionEvents() {
	}

	public record ItemAddedToCollection(UUID userId, UUID itemId, UUID hobbyId) {
	}

	public record ItemAddedToWishlist(UUID userId, UUID itemId, UUID hobbyId) {
	}

	public record TrackingStatusChanged(UUID userId, UUID itemId, UUID hobbyId, String oldStatus, String newStatus) {
	}

	public record ListCreated(UUID userId, UUID listId, String name, boolean publicList) {
	}

}
