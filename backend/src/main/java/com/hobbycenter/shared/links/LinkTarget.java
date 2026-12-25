package com.hobbycenter.shared.links;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Lo que un módulo enseña de un enlace a una página suya (ADR-315): cada uno reconoce sus rutas y
 * aplica sus propias reglas de quién puede verlas.
 */
public interface LinkTarget {

	/**
	 * @param path trozos de la ruta, sin parámetros ({@code /c/pokemon} → {@code [c, pokemon]})
	 * @param viewer quien mira el enlace
	 * @return vacío si la ruta no es suya; si no existe o no puede verla, vacío o {@code ApiException}
	 */
	Optional<LinkCard> resolve(List<String> path, UUID viewer);

	/**
	 * @param kind LISTING, COMMUNITY, TOPIC, LIST, SET, DASHBOARD, SHOP, PERSON o ITEM
	 * @param subtitle dato que ayuda a reconocerlo (ya en el idioma de quien mira)
	 */
	record LinkCard(@Schema(requiredMode = REQUIRED) String kind, @Schema(requiredMode = REQUIRED) String title,
			String subtitle, String imageUrl, Long priceCents, String currency) {

		public LinkCard(String kind, String title, String subtitle, String imageUrl) {
			this(kind, title, subtitle, imageUrl, null, null);
		}

	}

}
