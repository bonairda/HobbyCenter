package com.hobbycenter.shops;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Tiendas y sus equipos para otros módulos, p.ej. los sorteos de una tienda (ADR-326). */
public interface ShopTeams {

	/** @param editor si quien pregunta puede gestionarla (propietario o encargado) */
	record TeamShop(UUID id, String slug, String name, boolean verified, boolean editor) {
	}

	/** La tienda de la que es miembro (404 si no lo es, 403 sin la verificación en dos pasos). */
	TeamShop require(UUID userId, String slug);

	/** Como la anterior, por id. */
	TeamShop require(UUID userId, UUID shopId);

	/** ¿Alguno de sus propietarios tiene esta función? */
	boolean has(UUID shopId, String featureKey);

	/** De estas tiendas, las que no están suspendidas: id → nombre y dirección. */
	Map<UUID, ShopName> active(Collection<UUID> shopIds);

	Set<UUID> members(UUID shopId);

	record ShopName(String slug, String name) {
	}

}
