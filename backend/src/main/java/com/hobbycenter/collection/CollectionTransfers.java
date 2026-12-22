package com.hobbycenter.collection;

import java.time.LocalDate;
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
	 * Da de alta en la colección algo que la persona ya tiene en otra plataforma (Steam, ADR-133) y lo
	 * quita de la wishlist. Si ya lo tenía no cambia nada.
	 * @param status estado genérico ({@code IN_PROGRESS}, {@code PLANNED}) para quien no lo seguía; null =
	 * sin estado
	 * @return si se ha añadido
	 */
	boolean addOwned(UUID userId, UUID itemId, String status);

}
