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

	/** Una lista compartida con alguien por primera vez (ADR-141). */
	public record ListShared(UUID ownerId, UUID userId, UUID listId, String name, String route) {
	}

	/**
	 * Entrada nueva en el diario de actividad (ADR-102): una partida, lectura, visionado o sesión.
	 * @param kind PLAY, READ, WATCH o SESSION
	 * @param publicEntry la persona quiere que salga en la actividad
	 */
	public record ActivityLogged(UUID userId, UUID entryId, UUID itemId, UUID hobbyId, String kind,
			java.time.LocalDate day, boolean publicEntry) {
	}

	/**
	 * Algo de la lista de deseos de {@code userId} está disponible (ADR-095): en el mercado, en una
	 * tienda o más barato en una tienda.
	 * @param kind MARKETPLACE_LISTING, SHOP_PRODUCT, SHOP_PRICE_DROP o RELEASED (sale hoy)
	 * @param where quién lo ofrece (la tienda), si aplica
	 * @param priceCents precio, si lo hay (un intercambio no tiene)
	 */
	public record WishlistItemAvailable(UUID userId, UUID itemId, String kind, String title, Long priceCents,
			String currency, String where, String route) {
	}

	/** Alguien apunta que le ha prestado algo a otra persona de la aplicación. */
	public record LoanRecorded(UUID ownerId, UUID borrowerId, UUID loanId, String title) {
	}

	/**
	 * Hoy acaba el plazo de un préstamo con recordatorio (ADR-104): aviso a quien lo prestó.
	 * @param borrower nombre de quien lo tiene
	 */
	public record LoanDue(UUID ownerId, UUID loanId, UUID itemId, String title, String borrower) {
	}

	/** Un apunte del calendario de esa persona con recordatorio (ADR-244): hoy, mañana o en unos días. */
	public record CalendarNoteDue(UUID userId, UUID noteId, String hobby, String title, java.time.LocalDate day) {
	}

	/**
	 * Un set que la persona sigue (o uno propio) está completo (ADR-116). Se publica una sola vez.
	 * @param setKey clave del set ({@code card:…}, {@code series:…} o {@code list:…})
	 * @param official del catálogo (cuenta para los logros); los propios no
	 */
	public record SetCompleted(UUID userId, String setKey, String name, UUID hobbyId, String hobby, int size,
			boolean official) {
	}

	/**
	 * Se vende algo que le falta de un set que sigue con aviso (ADR-116); con el mismo límite que las
	 * alertas de la wishlist (una al día por item).
	 */
	public record SetItemAvailable(UUID userId, UUID itemId, String title, String setKey, String setName, Long priceCents,
			String currency, String where, String route) {
	}

	/**
	 * Alguien ofrece una carta (o lo que sea) de su colección para la lista de otra persona (ADR-168).
	 * @param route dirección de la lista
	 */
	public record DonationOffered(UUID recipientId, UUID donorId, UUID donationId, String title, String listName,
			String route) {
	}

	/** Quien recibe la donación confirma que la tiene: ya está en su colección. */
	public record DonationReceived(UUID donorId, UUID recipientId, UUID donationId, String title, String route) {
	}

	/**
	 * La donación se cancela. Si la cancela quien la recibe (o se borra la lista), quien la daba tiene
	 * que decir si aún la tiene ({@code askDonor}) para devolverla a su colección o dejarla fuera.
	 */
	public record DonationCancelled(UUID donorId, UUID cancelledBy, UUID donationId, String title, String route,
			boolean askDonor) {
	}

	/**
	 * Una tanda del escáner ha cambiado (ADR-358): para verla a la vez en otra pantalla de la misma persona.
	 * @param section el juego, en un hobby dividido @param added carta nueva; false = se ha corregido o quitado
	 * @param chosen de cuál se acaba de decir qué carta es, quizá en otra pantalla (ADR-377); null, de ninguna
	 */
	public record CardsScanned(UUID userId, UUID sessionId, String hobby, String section, boolean added, UUID chosen) {
	}

}
