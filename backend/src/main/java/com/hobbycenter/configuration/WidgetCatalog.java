package com.hobbycenter.configuration;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Catálogo de widgets y temas de dashboard (incluye los inactivos) para otros módulos. */
public interface WidgetCatalog {

	/** Todas las definiciones de widget, activas o no (cacheado). */
	List<WidgetDefinition> widgets();

	/** Todos los temas, activos o no (cacheado). */
	List<Theme> themes();

	default Optional<WidgetDefinition> widget(String code) {
		return widgets().stream().filter(w -> w.code().equals(code)).findFirst();
	}

	default Optional<Theme> theme(String code) {
		return themes().stream().filter(t -> t.code().equals(code)).findFirst();
	}

	/**
	 * @param moduleCode módulo del hobby que alimenta el widget; null = no depende de
	 * ninguno
	 * @param configSchema opciones editables:
	 * {@code {clave: {type: integer|string|text, min, max, default}}}
	 */
	record WidgetDefinition(String code, Map<String, String> name, String moduleCode, String requiredFeature,
			Map<String, Object> configSchema, int defaultW, int defaultH, int minW, int minH, boolean active) {
	}

	/** @param tokens p.ej. {@code {"accent": "#0277bd"}} */
	record Theme(String code, Map<String, String> name, Map<String, Object> tokens, String requiredFeature,
			boolean active) {
	}

}
