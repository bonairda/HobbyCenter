package com.hobbycenter.shops;

import java.util.UUID;

/** Eventos de las tiendas (Notification los convierte en avisos, ADR-078). */
public final class ShopEvents {

	private ShopEvents() {
	}

	/** Tienda nueva: queda por verificar. */
	public record ShopCreated(UUID shopId, UUID ownerId, String name) {
	}

	/**
	 * El equipo de HobbyCenter ha revisado la tienda (ADR-266).
	 * @param change VERIFIED, UNVERIFIED, SUSPENDED o REACTIVATED
	 */
	public record ShopReviewed(UUID shopId, java.util.List<UUID> ownerIds, String name, String change) {
	}

	/** Invitación al equipo de una tienda (hay que aceptarla). */
	public record ShopTeamInvited(UUID shopId, UUID userId, UUID ownerId, String shopName, String role) {
	}

	/**
	 * Reserva nueva o con otro estado; {@code status} PENDING, CONFIRMED, COMPLETED, CANCELLED o EXPIRED.
	 * @param reason por qué se cancela, si se ha dicho
	 */
	public record ReservationUpdated(UUID recipientId, UUID actorId, UUID reservationId, String title, String shopName,
			String status, String reason) {
	}

	/** Evento de una tienda cancelado: aviso a quien se apuntó. */
	public record ShopEventCancelled(UUID recipientId, UUID actorId, UUID eventId, String title, String shopName) {
	}

	/** Mensaje nuevo en la conversación de una reserva. */
	public record ReservationMessagePosted(UUID recipientId, UUID actorId, UUID reservationId, String title,
			String shopName) {
	}

}
