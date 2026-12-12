package com.hobbycenter.shared.admin;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Comprobaciones de la puesta en marcha (ADR-110): qué le falta a esta instalación para estar lista.
 * La implementa cada módulo con lo suyo (correo, pagos, catálogo…), como {@link AdminMetrics}; System
 * las junta en «Puesta en marcha» y filtra por los permisos de quien mira.
 */
public interface SetupChecks {

	List<SetupCheck> setupChecks();

	/** Cuánto importa: imprescindible para abrir, recomendable u opcional. */
	enum Level {
		REQUIRED, RECOMMENDED, OPTIONAL
	}

	/**
	 * @param key clave de texto ({@code admin.setup.checks.<key>.title} y {@code .hint})
	 * @param done ya está hecho
	 * @param route pantalla donde se hace (null si es configuración del servidor)
	 * @param permission permiso para verla (null = cualquiera con acceso al panel)
	 */
	record SetupCheck(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) Level level,
			@Schema(requiredMode = REQUIRED) boolean done, String route, String permission,
			@Schema(requiredMode = REQUIRED) int order) {
	}

}
