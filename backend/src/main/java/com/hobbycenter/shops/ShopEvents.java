package com.hobbycenter.shops;

import java.util.UUID;

/** Eventos de las tiendas (Notification los convierte en avisos, ADR-078). */
public final class ShopEvents {

	private ShopEvents() {
	}

	/** Reserva nueva o con otro estado; {@code status} PENDING, CONFIRMED, COMPLETED, CANCELLED o EXPIRED. */
	public record ReservationUpdated(UUID recipientId, UUID actorId, UUID reservationId, String title, String shopName,
			String status) {
	}

	/** Evento de una tienda cancelado: aviso a quien se apuntó. */
	public record ShopEventCancelled(UUID recipientId, UUID actorId, UUID eventId, String title, String shopName) {
	}

	/** Mensaje nuevo en la conversación de una reserva. */
	public record ReservationMessagePosted(UUID recipientId, UUID actorId, UUID reservationId, String title,
			String shopName) {
	}

}
