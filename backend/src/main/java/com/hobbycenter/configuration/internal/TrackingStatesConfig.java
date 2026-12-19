package com.hobbycenter.configuration.internal;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.hobbycenter.shared.web.ApiException;

/**
 * Comprueba los estados de seguimiento que guarda la administración en el módulo TRACKING de un hobby
 * (ADR-163, ADR-169): código, nombre en español, tipos a los que valen y nombre propio por tipo.
 */
final class TrackingStatesConfig {

	static final int MAX_STATES = 15;

	private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{1,29}");

	private TrackingStatesConfig() {
	}

	/** @param typeCodes códigos de los tipos de contenido del hobby */
	static void check(Map<String, Object> config, Set<String> typeCodes) {
		Object raw = config == null ? null : config.get("states");
		if (raw == null) {
			return;
		}
		if (!(raw instanceof List<?> states) || states.isEmpty() || states.size() > MAX_STATES) {
			throw invalid("states: between 1 and " + MAX_STATES);
		}
		Set<String> codes = new HashSet<>();
		for (Object entry : states) {
			if (!(entry instanceof Map<?, ?> state) || !(state.get("code") instanceof String code)
					|| !CODE.matcher(code).matches() || !codes.add(code)) {
				throw invalid("states: each one needs a unique code (A-Z, 0-9, _)");
			}
			label(state.get("label"), code);
			Object types = state.get("types");
			if (types != null && (!(types instanceof List<?> list)
					|| !list.stream().allMatch(t -> t instanceof String s && typeCodes.contains(s)))) {
				throw invalid("states." + code + ".types: content types of this hobby");
			}
			Object labels = state.get("labels");
			if (labels != null) {
				if (!(labels instanceof Map<?, ?> byType)) {
					throw invalid("states." + code + ".labels: a name for each content type");
				}
				for (Map.Entry<?, ?> e : byType.entrySet()) {
					if (!(e.getKey() instanceof String type) || !typeCodes.contains(type)) {
						throw invalid("states." + code + ".labels: content types of this hobby");
					}
					label(e.getValue(), code);
				}
			}
		}
	}

	private static void label(Object value, String code) {
		if (!(value instanceof Map<?, ?> label) || !(label.get("es") instanceof String es) || es.isBlank()
				|| label.values().stream().anyMatch(v -> !(v instanceof String s) || s.length() > 40)) {
			throw invalid("states." + code + ".label: a Spanish name of up to 40 characters");
		}
	}

	private static ApiException invalid(String message) {
		return ApiException.badRequest("validation", message);
	}

}
