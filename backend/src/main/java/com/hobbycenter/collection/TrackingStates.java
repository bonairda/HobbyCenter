package com.hobbycenter.collection;

import java.util.Map;

/**
 * Estados de seguimiento que significan lo mismo aunque cada hobby los llame a su manera (ADR-132):
 * «Jugando», «Leyendo» o «Montando» son «En curso». Donde se mezclan hobbies cuentan como uno.
 */
public final class TrackingStates {

	public static final String IN_PROGRESS = "IN_PROGRESS";

	public static final String PLANNED = "PLANNED";

	private static final Map<String, String> SAME = Map.of("PLAYING", IN_PROGRESS, "READING", IN_PROGRESS, "WATCHING",
			IN_PROGRESS, "BUILDING", IN_PROGRESS, "PAINTING", IN_PROGRESS, "BACKLOG", PLANNED, "UNBUILT", PLANNED, "SEALED",
			PLANNED);

	/** Nombre común de los estados agrupados. */
	private static final Map<String, Map<String, String>> LABELS = Map.of(IN_PROGRESS,
			Map.of("es", "En curso", "en", "In progress"), PLANNED, Map.of("es", "Pendiente", "en", "Planned"));

	public static final String ON_HOLD = "ON_HOLD";

	public static final String FINISHED = "FINISHED";

	public static final String COMPLETED = "COMPLETED";

	private TrackingStates() {
	}

	/** Código común de un estado; el mismo si no tiene equivalente. */
	public static String common(String code) {
		return code == null ? null : SAME.getOrDefault(code, code);
	}

	/** Acabado: terminado o, donde es distinto (videojuegos, ADR-316), completado del todo. */
	public static boolean done(String code) {
		return COMPLETED.equals(code) || FINISHED.equals(code);
	}

	/** Todos los códigos que significan ese estado común. */
	public static java.util.Set<String> codesOf(String common) {
		java.util.Set<String> out = new java.util.TreeSet<>();
		out.add(common);
		SAME.forEach((code, to) -> {
			if (to.equals(common)) {
				out.add(code);
			}
		});
		return out;
	}

	public static boolean same(String a, String b) {
		return a != null && common(a).equals(common(b));
	}

	/** Etiqueta del código común, o la propia del hobby si ese estado no se agrupa. */
	public static Map<String, String> label(String commonCode, Map<String, String> own) {
		return LABELS.getOrDefault(commonCode, own);
	}

}
