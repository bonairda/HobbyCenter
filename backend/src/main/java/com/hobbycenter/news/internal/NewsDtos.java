package com.hobbycenter.news.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Vistas y peticiones de la API de noticias (ADR-048). */
final class NewsDtos {

	private NewsDtos() {
	}

	/**
	 * @param url enlace a la noticia original
	 * @param source nombre de la fuente
	 * @param hobby slug del hobby
	 * @param items items del catálogo relacionados
	 */
	record NewsView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			String summary, @Schema(requiredMode = REQUIRED) String url, String imageUrl,
			@Schema(requiredMode = REQUIRED) String source, @Schema(requiredMode = REQUIRED) String hobby,
			@Schema(requiredMode = REQUIRED) String language, @Schema(requiredMode = REQUIRED) Instant publishedAt,
			@Schema(requiredMode = REQUIRED) List<NewsItemView> items) {
	}

	/** Item relacionado con una noticia; {@code hobby} = slug para enlazar la ficha. */
	record NewsItemView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) String hobby) {
	}

	/**
	 * @param hobby slug del hobby
	 * @param newsCount noticias importadas (visibles y ocultas)
	 * @param lastError error de la última importación; null si fue bien
	 */
	record NewsSourceView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name,
			@Schema(requiredMode = REQUIRED) String type, @Schema(requiredMode = REQUIRED) String url,
			@Schema(requiredMode = REQUIRED) String hobby, @Schema(requiredMode = REQUIRED) String language,
			@Schema(requiredMode = REQUIRED) boolean active, @Schema(requiredMode = REQUIRED) int fetchIntervalMinutes,
			Instant lastFetchedAt, String lastError, @Schema(requiredMode = REQUIRED) long newsCount,
			String section) {
	}

	/**
	 * @param hobby slug de un hobby activo
	 * @param language idioma de las noticias ({@code es}, {@code en})
	 * @param section obligatoria si el hobby se divide (p. ej. el juego de cartas, ADR-124)
	 * @param fetchIntervalMinutes cada cuánto se importa (15-1440; por defecto 60)
	 */
	record NewsSourceRequest(String name, String url, String hobby, String language, Boolean active,
			Integer fetchIntervalMinutes, String section) {
	}

	/**
	 * Resultado de una importación.
	 * @param read entradas válidas leídas del feed
	 * @param created noticias nuevas
	 * @param error motivo del fallo; null si fue bien
	 */
	record FetchResultView(@Schema(requiredMode = REQUIRED) int read, @Schema(requiredMode = REQUIRED) int created,
			String error) {
	}

}
