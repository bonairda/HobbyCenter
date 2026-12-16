package com.hobbycenter.integration;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Qué item del catálogo es cada juego de Steam (ADR-133). Lo resuelve la fuente de videojuegos
 * (IGDB guarda el número de Steam de cada juego) e importa los que falten.
 */
public interface SteamCatalog {

	/** La fuente de videojuegos está activa y con credenciales. */
	boolean available();

	/** Tipo de contenido de los videojuegos, o null si no hay fuente. */
	UUID gameType();

	/**
	 * @param appIds números de Steam; mejor en tandas pequeñas, porque importar descarga imágenes
	 * @return item de cada uno; los que la fuente no conoce no aparecen
	 * @throws SteamCatalogUnavailable si la fuente no responde: no significa que no los conozca
	 */
	Map<String, UUID> resolve(Collection<String> appIds, UUID actorId);

	/** La fuente de videojuegos no responde o rechaza las credenciales. */
	class SteamCatalogUnavailable extends RuntimeException {

		public SteamCatalogUnavailable(String message, Throwable cause) {
			super(message, cause);
		}

	}

}
