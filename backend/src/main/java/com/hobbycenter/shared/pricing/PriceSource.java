package com.hobbycenter.shared.pricing;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Precios de items para estimar el valor de una colección (ADR-100): ventas cerradas y precios
 * pedidos en el mercado (Marketplace) y en las tiendas (Shops), y el precio de Cardmarket que traen
 * las cartas (Content, ADR-179). Cada módulo da los suyos con sus
 * tablas; Collection los junta.
 */
public interface PriceSource {

	enum Kind {

		/** Venta cerrada: lo que de verdad se pagó. */
		SALE,
		/** Precio pedido en un anuncio o una tienda (aún sin vender). */
		ASKING,
		/** Precio de mercado que da una fuente de fuera para ese item (Cardmarket en las cartas, ADR-179). */
		MARKET

	}

	/** Precios de esos items desde {@code since} (por unidad). */
	List<PricePoint> prices(Collection<UUID> itemIds, Instant since);

	/**
	 * @param editionId edición vendida, si se indicó (ADR-099)
	 * @param condition estado (MINT, NEAR_MINT, GOOD, PLAYED, POOR), si se indicó
	 */
	record PricePoint(UUID itemId, UUID editionId, long priceCents, String currency, Kind kind, String condition,
			Instant at) {
	}

}
