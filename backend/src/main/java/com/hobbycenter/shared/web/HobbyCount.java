package com.hobbycenter.shared.web;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Cuántas cosas hay de cada hobby, para elegir uno en las pantallas que reúnen varios (ADR-192).
 * @param hobby slug, o null si no es de ninguno en concreto
 */
public record HobbyCount(String hobby, @Schema(requiredMode = REQUIRED) long count) {

	/** Valor de {@code ?hobby=} para lo que no es de ningún hobby. */
	public static final String GENERAL = "general";

	/** De id de hobby a slug; lo que no tiene hobby (o ya no existe), junto. */
	public static List<HobbyCount> of(Collection<Map.Entry<java.util.UUID, Long>> counts,
			Map<java.util.UUID, String> slugs) {
		Map<String, Long> out = new TreeMap<>();
		counts.forEach(e -> out.merge(e.getKey() == null ? "" : slugs.getOrDefault(e.getKey(), ""), e.getValue(), Long::sum));
		return out.entrySet().stream().map(e -> new HobbyCount(e.getKey().isEmpty() ? null : e.getKey(), e.getValue())).toList();
	}

}
