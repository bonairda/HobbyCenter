package com.hobbycenter.collection;

import java.util.Map;
import java.util.UUID;

/**
 * Eventos de dominio de Collection (los consumen Social, Fase 8, y Engagement, Fase 12).
 * {@code privateEntry}: el item está marcado como privado (no debe aparecer en la
 * actividad pública).
 */
public final class CollectionEvents {

	private CollectionEvents() {
	}

	public record ItemAddedToCollection(UUID userId, UUID itemId, UUID hobbyId, boolean privateEntry) {
	}

	public record ItemAddedToWishlist(UUID userId, UUID itemId, UUID hobbyId, boolean privateEntry) {
	}

	/** @param newStatusLabel etiqueta i18n del estado nuevo (los estados los configura cada hobby) */
	public record TrackingStatusChanged(UUID userId, UUID itemId, UUID hobbyId, String oldStatus, String newStatus,
			Map<String, String> newStatusLabel, boolean privateEntry) {
	}

	public record ListCreated(UUID userId, UUID listId, String name, boolean publicList) {
	}

}
