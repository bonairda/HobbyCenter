package com.hobbycenter.shared.digest;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Resumen por email (ADR-083): cada módulo aporta las novedades de lo que la persona sigue
 * (comunidades, personas, tiendas) con sus propias tablas; Notification las junta en el correo y
 * en la vista previa. Así ningún módulo lee tablas de otro.
 */
public interface DigestSource {

	/** Orden de la sección en el resumen (menor primero). */
	int order();

	/**
	 * Novedades desde {@code since}, o vacío si no hay ninguna.
	 * @param language idioma de la persona (es o en)
	 * @param limit máximo de entradas que se muestran (el total puede ser mayor)
	 */
	Optional<DigestSection> section(UUID userId, Instant since, String language, int limit);

	/**
	 * @param key identificador de la sección (COMMUNITIES, PEOPLE, SHOPS)
	 * @param total cuántas novedades hay en total
	 */
	record DigestSection(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) String title,
			@Schema(requiredMode = REQUIRED) List<DigestEntry> entries, @Schema(requiredMode = REQUIRED) int total) {
	}

	/** @param path ruta de la app (se completa con la URL pública al enviar el email) */
	record DigestEntry(@Schema(requiredMode = REQUIRED) String title, String detail,
			@Schema(requiredMode = REQUIRED) String path) {
	}

}
