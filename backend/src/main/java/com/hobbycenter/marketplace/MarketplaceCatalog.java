package com.hobbycenter.marketplace;

import java.util.Optional;
import java.util.UUID;

/** Lectura del mercado para otros módulos: Moderation (reportes de anuncios). */
public interface MarketplaceCatalog {

	/** Anuncio (en cualquier estado). */
	Optional<ListingRef> listing(UUID listingId);

	/** Retira un anuncio activo (moderación desde un reporte); false si no estaba activo. */
	boolean removeListing(UUID listingId);

	/** @param path ruta de la web al anuncio */
	record ListingRef(UUID id, UUID sellerId, String title, String path, UUID hobbyId) {
	}

}
