package com.hobbycenter.marketplace;

import java.util.UUID;

/**
 * Eventos del mercado (los consume Notification). {@code recipientId} es a quien hay que
 * avisar, {@code actorId} quien hizo la acción y {@code title} el título del item.
 */
public final class MarketplaceEvents {

	private MarketplaceEvents() {
	}

	/** Oferta nueva o contraoferta. */
	public record OfferReceived(UUID recipientId, UUID actorId, UUID listingId, UUID offerId, String title) {
	}

	public record OfferAccepted(UUID recipientId, UUID actorId, UUID transactionId, String title) {
	}

	public record OfferRejected(UUID recipientId, UUID actorId, UUID listingId, String title) {
	}

	/** El anuncio se cerró (o ya no quedan bastantes) con la oferta de {@code recipientId} sin contestar. */
	public record OfferClosed(UUID recipientId, UUID actorId, UUID listingId, String title) {
	}

	/** @param status nuevo estado: SHIPPED, COMPLETED, CANCELLED o DISPUTED */
	public record TransactionUpdated(UUID recipientId, UUID actorId, UUID transactionId, String title, String status) {
	}

	public record MessagePosted(UUID recipientId, UUID actorId, UUID transactionId, String title) {
	}

}
