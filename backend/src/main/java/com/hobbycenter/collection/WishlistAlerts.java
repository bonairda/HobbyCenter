package com.hobbycenter.collection;

import java.util.UUID;

/**
 * Alertas de la lista de deseos (ADR-095). Marketplace y Shops avisan cuando un item aparece a la
 * venta; Collection decide a quién avisar: quien lo tiene en su lista de deseos con las alertas
 * activadas, si el precio no pasa de su máximo (y en la misma moneda), como mucho una vez al día por
 * item y tipo. Publica {@link CollectionEvents.WishlistItemAvailable} para cada persona.
 */
public interface WishlistAlerts {

	enum Kind {

		/** Un anuncio nuevo en el mercado. */
		MARKETPLACE_LISTING,
		/** Una tienda lo tiene (producto nuevo o vuelve a tener existencias). */
		SHOP_PRODUCT,
		/** Una tienda lo ha rebajado. */
		SHOP_PRICE_DROP,
		/** Sale hoy (calendario de lanzamientos, ADR-103). */
		RELEASED,
		/** Su precio de mercado ha bajado hasta el máximo que se puso (ADR-337). */
		MARKET_PRICE

	}

	/**
	 * @param priceCents null si no tiene precio (intercambio): solo avisa a quien no puso máximo
	 * @param where quién lo ofrece (nombre de la tienda) o null
	 * @param route pantalla donde verlo
	 * @param excludeUserId quien lo pone a la venta (no se le avisa)
	 * @return a cuántas personas se avisó
	 */
	int itemAvailable(UUID itemId, Kind kind, Long priceCents, String currency, String where, String route,
			UUID excludeUserId);

}
