package com.hobbycenter.shared.audience;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Grupos de personas para anuncios y comunicaciones (ADR-091): cada módulo resuelve los suyos con
 * sus tablas. Un segmento que no es suyo devuelve vacío.
 */
public interface AudienceSegments {

	List<SegmentInfo> segments();

	/** Ids de las personas del segmento (activas); vacío si el segmento no es de este módulo. */
	Optional<Set<UUID>> members(String key, String param);

	/** ¿Está esta persona en el segmento? Vacío si el segmento no es de este módulo. */
	Optional<Boolean> contains(String key, String param, UUID userId);

	/**
	 * @param param qué parámetro pide: null (ninguno), HOBBY (slug), LANGUAGE (es/en) o DAYS (7, 30, 90)
	 */
	record SegmentInfo(@Schema(requiredMode = REQUIRED) String key, String param,
			@Schema(requiredMode = REQUIRED) int order) {
	}

}
