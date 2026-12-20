package com.hobbycenter.shared.search;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Búsqueda global (ADR-081): cada módulo busca en lo suyo y devuelve resultados listos para
 * pintar; System los junta. Así ningún módulo lee tablas de otro. Solo lo que quien busca puede
 * ver (perfiles privados, comunidades privadas y bloqueos fuera).
 */
public interface SearchProvider {

	/** Tipo de resultado: ITEM, PERSON, SHOP, COMMUNITY o TOPIC (orden de los grupos). */
	String type();

	/**
	 * @param query texto (ya recortado, 2 caracteres o más)
	 * @param viewer quien busca (null si no ha iniciado sesión)
	 */
	List<SearchHit> search(String query, UUID viewer, int limit);

	/** Solo lo de un hobby (slug), en lo que es de un hobby; lo demás no cambia (ADR-192). */
	default List<SearchHit> search(String query, String hobby, UUID viewer, int limit) {
		return search(query, viewer, limit);
	}

	/**
	 * @param route ruta de la app a la que lleva
	 * @param icon icono si no hay imagen
	 */
	record SearchHit(@Schema(requiredMode = REQUIRED) String id, @Schema(requiredMode = REQUIRED) String title,
			String subtitle, String imageUrl, String icon, @Schema(requiredMode = REQUIRED) String route) {
	}

}
