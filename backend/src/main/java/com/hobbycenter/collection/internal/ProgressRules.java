package com.hobbycenter.collection.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.hobbycenter.configuration.HobbyCatalog.ProgressUnit;
import com.hobbycenter.shared.web.ApiException;

/** Progreso por unidades (episodios, capítulos, tomos; ADR-121). */
final class ProgressRules {

	/** Tope cuando no se sabe cuántas hay (como el de los votos por episodio). */
	static final int MAX = 20_000;

	/** Vale por la unidad principal del item: lo usa la importación, que no sabe el tipo. */
	static final String COUNT = "count";

	/** Logros de un juego: conseguidos y cuántos tiene. Los pone la plataforma, no la persona (ADR-303). */
	static final String ACHIEVEMENTS = "achievements";

	static final String ACHIEVEMENTS_TOTAL = "achievementsTotal";

	private ProgressRules() {
	}

	/** Las unidades que tiene este item: unas páginas sin saber cuántas son no cuentan nada (ADR-303). */
	static List<ProgressUnit> of(List<ProgressUnit> units, Map<String, Object> attributes) {
		return units.stream().filter(u -> u.parts() || u.totalOf(attributes) != null).toList();
	}

	/** El porcentaje, o null si el item no tiene nada que contar: ni logros ni unidades. */
	static Integer percent(Map<String, Object> progress, List<ProgressUnit> units, Map<String, Object> attributes) {
		return progress.get("percent") instanceof Number n
				&& (progress.containsKey(ACHIEVEMENTS_TOTAL) || !of(units, attributes).isEmpty()) ? n.intValue() : null;
	}

	/** Lo que mandan los logros vale lo que hubiera: guardar desde una pantalla abierta no los pisa. */
	static Map<String, Object> keepAchievements(Map<String, Object> progress, Map<String, Object> before) {
		Map<String, Object> out = new HashMap<>(progress);
		out.remove(ACHIEVEMENTS);
		out.remove(ACHIEVEMENTS_TOTAL);
		if (before != null && before.containsKey(ACHIEVEMENTS_TOTAL)) {
			for (String key : List.of(ACHIEVEMENTS, ACHIEVEMENTS_TOTAL, "percent")) {
				out.put(key, before.get(key));
			}
		}
		return out;
	}

	/**
	 * Deja cada unidad entre 0 y su total (sin el 0) y calcula el porcentaje con la principal. Se
	 * recorta en vez de fallar: el total del catálogo puede cambiar después de apuntarlo.
	 * @param completed acaba de darse por terminado: se rellena lo que se sabe
	 */
	static Map<String, Object> normalize(Map<String, Object> progress, List<ProgressUnit> units,
			Map<String, Object> attributes, boolean completed) {
		Map<String, Object> out = new HashMap<>(progress);
		Object count = out.remove(COUNT);
		if (units.isEmpty()) {
			return out;
		}
		if (count != null) {
			out.putIfAbsent(units.getFirst().key(), count);
		}
		boolean any = false;
		for (ProgressUnit unit : units) {
			Integer total = unit.totalOf(attributes);
			Object raw = completed && total != null ? total : out.get(unit.key());
			if (raw != null && !(raw instanceof Number)) {
				throw ApiException.badRequest("validation", "progress." + unit.key() + ": must be a number");
			}
			int value = raw == null ? 0 : Math.clamp(((Number) raw).longValue(), 0, total == null ? MAX : total);
			any |= out.containsKey(unit.key()) || value > 0;
			if (value == 0) {
				out.remove(unit.key());
			}
			else {
				out.put(unit.key(), value);
			}
		}
		if (any) {
			out.remove("percent");
			units.stream()
				.filter(u -> u.totalOf(attributes) != null && out.containsKey(u.key()))
				.findFirst()
				.ifPresent(u -> out.put("percent", ((Number) out.get(u.key())).intValue() * 100 / u.totalOf(attributes)));
		}
		return out;
	}

}
