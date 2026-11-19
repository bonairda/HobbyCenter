package com.hobbycenter.collection;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Lectura mínima de listas para otros módulos (p.ej. Moderation). */
public interface ListCatalog {

	/** Nombre de las listas no borradas, por id. */
	Map<UUID, String> names(Collection<UUID> listIds);

}
