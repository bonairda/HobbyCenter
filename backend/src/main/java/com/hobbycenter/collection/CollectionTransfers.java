package com.hobbycenter.collection;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.UUID;

/**
 * Cambios de colección por un traspaso entre usuarios (Fase 15: el mercado, al completar
 * una venta o un intercambio y si el usuario lo pide). Aplica las reglas habituales de la
 * colección (módulos del hobby, límite de items).
 */
public interface CollectionTransfers {

	/**
	 * Resta unidades de la colección; si no quedan, el item sale de ella (se conservan
	 * wishlist y seguimiento). No hace nada si el item ya no estaba en la colección.
	 */
	void giveAway(UUID userId, UUID itemId, int quantity);

	/**
	 * Suma unidades a la colección (o da de alta el item) y lo quita de la wishlist. Precio
	 * por unidad, moneda y fecha solo se guardan en un alta.
	 */
	void receive(UUID userId, UUID itemId, int quantity, Long unitPriceCents, String currency, LocalDate acquiredAt);

	/** Como {@link #giveAway(UUID, UUID, int)}, de las copias en ese idioma. */
	void giveAway(UUID userId, UUID itemId, int quantity, String language);

	/** Como {@link #receive(UUID, UUID, int, Long, String, LocalDate)}, copias en ese idioma. */
	void receive(UUID userId, UUID itemId, int quantity, String language, Long unitPriceCents, String currency,
			LocalDate acquiredAt);

	/**
	 * Apunta el estado de algo que la persona tiene en otra plataforma (Steam, ADR-133). Nunca lo pone en
	 * la colección, que es para lo físico (ADR-243), y lo quita de la wishlist. Un estado puesto a mano no
	 * se toca, salvo «pendiente», que pasa a lo que toque.
	 * @param status estado genérico ({@code IN_PROGRESS}, {@code PLANNED}, {@code COMPLETED}…)
	 * @return si ha cambiado algo
	 */
	boolean track(UUID userId, UUID itemId, String status);

	/** Cuándo se usó algo por última vez en la otra plataforma, y si allí ya está todo hecho. */
	record Played(UUID itemId, Instant last, boolean done) {
	}

	/**
	 * El estado sigue a lo que se usa (ADR-382): lo pendiente o en pausa que se ha usado después de ponerlo
	 * así pasa a en curso, y lo que lleva en curso sin usarse {@code idle}, a pendiente. Con todo hecho, a
	 * completado. Lo que no tiene estado, no se da de alta.
	 */
	void follow(UUID userId, Collection<Played> played, Duration idle);

	/** Un estado genérico ({@code PLANNED}…) con el código de ese hobby; null si no lo tiene. */
	String statusIn(UUID hobbyId, String status);

	/** La persona ha conectado la plataforma de donde salen sus datos de ese hobby: no hay que ofrecérselo más. */
	void brought(UUID userId, String hobbySlug);

	/** Cuándo se empezó y se terminó algo, según la otra plataforma; null lo que no se sabe. */
	record PlayedDates(UUID itemId, LocalDate started, LocalDate finished) {
	}

	/**
	 * Pone las fechas que faltan en lo que tiene estado (ADR-293): la de inicio si no está pendiente y la de
	 * fin si está terminado. Lo que ya tiene fecha no se toca.
	 */
	void fillDates(UUID userId, Collection<PlayedDates> dates);

	/** Logros de un juego en la otra plataforma: los conseguidos y cuántos tiene. */
	record Achieved(UUID itemId, int unlocked, int total) {
	}

	/** Los logros son el progreso de un juego (ADR-303). Solo en lo que ya está entre lo suyo. */
	void achieved(UUID userId, Collection<Achieved> games);

	/**
	 * De {@code itemIds}, lo que está en la colección sin ningún dato de una copia física (precio, fecha,
	 * estado de conservación, edición…): lo que entró solo desde otra plataforma.
	 */
	java.util.Set<UUID> bare(UUID userId, java.util.Collection<UUID> itemIds);

	/** Saca el item de la colección y conserva lo demás (estado, nota, wishlist). */
	void takeOut(UUID userId, UUID itemId);

}
