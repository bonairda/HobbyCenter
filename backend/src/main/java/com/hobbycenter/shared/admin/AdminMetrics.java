package com.hobbycenter.shared.admin;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Cifras para el resumen de administración (ADR-072). La implementa cada módulo con sus
 * propias tablas; System las junta y filtra por los permisos de quien mira, así ningún
 * módulo lee tablas de otro.
 */
public interface AdminMetrics {

	List<AdminMetric> metrics();

	/** Grupo del resumen: lo que espera una acción, la seguridad o la actividad. */
	enum Group {
		ATTENTION, SECURITY, ACTIVITY
	}

	/**
	 * @param key clave de texto ({@code admin.overview.metrics.<key>})
	 * @param route pantalla donde se atiende
	 * @param permission permiso necesario para verla (null = cualquiera con acceso al panel)
	 * @param order orden dentro del grupo
	 */
	record AdminMetric(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) Group group,
			@Schema(requiredMode = REQUIRED) long value, String icon, String route, String permission,
			@Schema(requiredMode = REQUIRED) int order) {
	}

}
