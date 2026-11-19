package com.hobbycenter.dashboard.internal;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.configuration.WidgetCatalog;
import com.hobbycenter.configuration.WidgetCatalog.Theme;
import com.hobbycenter.configuration.WidgetCatalog.WidgetDefinition;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.shared.web.ApiException;

/**
 * Qué widgets y temas puede usar un usuario en un dashboard (invariantes de
 * 03-dominios-ddd.md#dashboard) y limpieza de la configuración de cada widget según su
 * {@code config_schema}.
 */
@Component
class WidgetRules {

	/** Motivo por el que un widget no se puede usar; null = disponible. */
	enum Unavailable {

		/** Desactivado en el catálogo. */
		INACTIVE,
		/** Su módulo no está activo en el hobby (o en ningún hobby, si es global). */
		MODULE_DISABLED,
		/** Falta el entitlement que exige. */
		ENTITLEMENT_REQUIRED

	}

	private final WidgetCatalog catalog;

	private final HobbyCatalog hobbies;

	private final EntitlementService entitlements;

	WidgetRules(WidgetCatalog catalog, HobbyCatalog hobbies, EntitlementService entitlements) {
		this.catalog = catalog;
		this.hobbies = hobbies;
		this.entitlements = entitlements;
	}

	Optional<WidgetDefinition> definition(String code) {
		return catalog.widget(code);
	}

	/** @param hobby null = dashboard global */
	Unavailable check(UUID userId, WidgetDefinition def, HobbySummary hobby) {
		if (!def.active()) {
			return Unavailable.INACTIVE;
		}
		if (def.moduleCode() != null) {
			boolean enabled = hobby != null ? hobby.moduleEnabled(def.moduleCode())
					: hobbies.activeHobbies().stream().anyMatch(h -> h.moduleEnabled(def.moduleCode()));
			if (!enabled) {
				return Unavailable.MODULE_DISABLED;
			}
		}
		if (def.requiredFeature() != null && !entitlements.has(userId, def.requiredFeature())) {
			return Unavailable.ENTITLEMENT_REQUIRED;
		}
		return null;
	}

	WidgetDefinition requireUsable(UUID userId, String code, HobbySummary hobby) {
		WidgetDefinition def = definition(code)
			.orElseThrow(() -> ApiException.badRequest("validation", "Unknown widget: " + code));
		Unavailable reason = check(userId, def, hobby);
		if (reason != null) {
			throw ApiException.unprocessable("widget-unavailable", "Widget " + code + " is not available: " + reason);
		}
		return def;
	}

	boolean themeUsable(UUID userId, Theme theme) {
		return theme.active() && (theme.requiredFeature() == null || entitlements.has(userId, theme.requiredFeature()));
	}

	/** Tema por código; null o DEFAULT = sin tema. */
	String requireTheme(UUID userId, String code) {
		if (code == null || code.isBlank() || code.equals("DEFAULT")) {
			return null;
		}
		Theme theme = catalog.theme(code).orElseThrow(() -> ApiException.badRequest("validation", "Unknown theme: " + code));
		if (!themeUsable(userId, theme)) {
			throw ApiException.unprocessable("theme-unavailable", "Theme " + code + " is not available");
		}
		return code;
	}

	/**
	 * Solo las claves del schema, con su tipo y rango; las que faltan toman el valor por
	 * defecto. Lanza 400 si un valor no es válido.
	 */
	@SuppressWarnings("unchecked")
	static Map<String, Object> cleanConfig(WidgetDefinition def, Map<String, Object> config) {
		Map<String, Object> input = config == null ? Map.of() : config;
		Map<String, Object> clean = new HashMap<>();
		def.configSchema().forEach((key, rawSpec) -> {
			Map<String, Object> spec = rawSpec instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
			Object value = input.containsKey(key) ? input.get(key) : spec.get("default");
			if (value == null) {
				return;
			}
			String type = String.valueOf(spec.getOrDefault("type", "string"));
			String field = "config." + key;
			switch (type) {
				case "integer" -> {
					if (!(value instanceof Number n) || n.doubleValue() != Math.rint(n.doubleValue())) {
						throw ApiException.badRequest("validation", field + ": integer expected");
					}
					long v = n.longValue();
					if ((spec.get("min") instanceof Number min && v < min.longValue())
							|| (spec.get("max") instanceof Number max && v > max.longValue())) {
						throw ApiException.badRequest("validation",
								field + ": between " + spec.get("min") + " and " + spec.get("max"));
					}
					clean.put(key, (int) v);
				}
				default -> {
					if (!(value instanceof String s)) {
						throw ApiException.badRequest("validation", field + ": text expected");
					}
					int max = spec.get("max") instanceof Number m ? m.intValue() : 100;
					if (s.length() > max) {
						throw ApiException.badRequest("validation", field + ": maximum " + max + " characters");
					}
					clean.put(key, s);
				}
			}
		});
		return clean;
	}

}
