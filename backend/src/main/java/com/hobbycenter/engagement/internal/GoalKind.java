package com.hobbycenter.engagement.internal;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.engagement.internal.GoalService.GoalMetric;

/**
 * Un reto de los que ofrece un hobby (ADR-316), de {@code config.goals} del módulo ACHIEVEMENTS:
 * «Terminar juegos», «Leer mangas»…
 * @param types códigos de tipo de contenido que cuentan; vacío = todos
 * @param one el reto con meta 1; {@code many}, con más ({@code {n}} es la meta)
 */
record GoalKind(String code, GoalMetric metric, Set<String> types, Map<String, String> name, Map<String, String> one,
		Map<String, String> many) {

	/** Lo que se puede proponer uno en ese hobby, con los módulos que tiene encendidos. */
	static List<GoalKind> of(HobbySummary hobby) {
		return hobby.modules()
			.stream()
			.filter(m -> m.code().equals(AchievementService.MODULE))
			.findFirst()
			.map(m -> m.config() == null ? null : m.config().get("goals"))
			.filter(List.class::isInstance)
			.map(raw -> ((List<?>) raw).stream().map(GoalKind::parse).filter(k -> k != null && k.fits(hobby)).toList())
			.orElse(List.of());
	}

	/** «Terminar 12 juegos», en todos los idiomas. */
	Map<String, String> label(int target) {
		Map<String, String> out = new TreeMap<>();
		(target == 1 ? one : many).forEach((lang, text) -> out.put(lang, text.replace("{n}", String.valueOf(target))));
		return out;
	}

	private boolean fits(HobbySummary hobby) {
		return switch (metric) {
			case FINISHED, COMPLETED -> hobby.moduleEnabled("TRACKING");
			case ADDED -> hobby.moduleEnabled("COLLECTION");
			default -> true;
		};
	}

	/** Lo que esté mal escrito en la configuración no se ofrece. */
	private static GoalKind parse(Object raw) {
		if (!(raw instanceof Map<?, ?> m) || !(m.get("code") instanceof String code) || code.length() > 40) {
			return null;
		}
		try {
			GoalMetric metric = GoalMetric.valueOf(String.valueOf(m.get("metric")));
			Set<String> types = new HashSet<>();
			if (m.get("types") instanceof List<?> list) {
				list.forEach(t -> types.add(String.valueOf(t)));
			}
			Map<String, String> name = text(m.get("name"));
			Map<String, String> many = text(m.get("many"));
			Map<String, String> one = text(m.get("one"));
			return metric == GoalMetric.CUSTOM || name.isEmpty() || many.isEmpty() ? null
					: new GoalKind(code, metric, types, name, one.isEmpty() ? many : one, many);
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

	private static Map<String, String> text(Object raw) {
		Map<String, String> out = new TreeMap<>();
		if (raw instanceof Map<?, ?> m) {
			m.forEach((k, v) -> {
				if (v instanceof String s && !s.isBlank()) {
					out.put(String.valueOf(k), s);
				}
			});
		}
		return out;
	}

}
