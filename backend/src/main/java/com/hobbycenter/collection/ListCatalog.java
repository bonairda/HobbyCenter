package com.hobbycenter.collection;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Listas para otros módulos (p.ej. Moderation, Social): lectura mínima y ocultación por moderación. */
public interface ListCatalog {

	/** Nombre de las listas no borradas, por id. */
	Map<UUID, String> names(Collection<UUID> listIds);

	/** Nombre de las listas no borradas y públicas, por id. */
	Map<UUID, String> publicNames(Collection<UUID> listIds);

	/** Dueño de una lista no borrada. */
	Optional<UUID> owner(UUID listId);

	/** Hobby de una lista no borrada; vacío si es de varios. */
	Optional<UUID> hobby(UUID listId);

	/**
	 * Moderación: hace privada una lista pública (deja de verla nadie más que su dueño).
	 * @return {@code false} si ya era privada o no existe
	 */
	boolean hide(UUID listId);

}
