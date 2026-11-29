package com.hobbycenter.shared.admin;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Tendencias del resumen de administración (ADR-087): cada módulo da sus series diarias con sus
 * propias tablas, como {@link AdminMetrics}. System las junta y filtra por permisos.
 */
public interface AdminTrends {

	/** Series diarias desde {@code from} (incluido) hasta hoy, con los días sin datos a 0. */
	List<AdminTrend> trends(LocalDate from);

	/**
	 * @param key clave de texto ({@code admin.overview.trends.<key>})
	 * @param permission permiso necesario para verla (null = cualquiera con acceso al panel)
	 * @param counts un valor por día, del más antiguo al más reciente
	 */
	record AdminTrend(@Schema(requiredMode = REQUIRED) String key, String icon, String permission,
			@Schema(requiredMode = REQUIRED) int order, @Schema(requiredMode = REQUIRED) List<Long> counts) {
	}

}
