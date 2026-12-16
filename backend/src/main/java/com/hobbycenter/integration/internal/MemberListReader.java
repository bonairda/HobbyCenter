package com.hobbycenter.integration.internal;

import java.time.LocalDate;
import java.util.List;

/** Una web de la que se lee la lista pública de una persona (ADR-135). */
interface MemberListReader {

	String code();

	String name();

	/** Integración del catálogo cuyos ids usa (ANILIST o TMDB): dice el hobby y trae lo que falte. */
	String catalog();

	/** Necesita una clave de la web (gratuita), puesta en administración. */
	default boolean needsKey() {
		return false;
	}

	/** Comprueba la clave; {@link CatalogConnector.ConnectorException} si la web no la acepta. */
	default void testKey(String key) {
	}

	/**
	 * @param key clave del servidor, o null si no hace falta
	 * @throws ListNotFound si la persona no existe o su lista es privada
	 */
	List<Entry> read(String username, String key);

	/**
	 * @param second es del segundo tipo del hobby: manga (y no anime) o serie (y no película)
	 * @param externalId id en la integración del catálogo; null si no se conoce
	 */
	record Entry(boolean second, String externalId, String title, String status, Integer rating,
			Integer progress, LocalDate startedAt, LocalDate finishedAt, String notes) {
	}

	class ListNotFound extends RuntimeException {

		ListNotFound() {
			super("User not found or private");
		}

	}

}
