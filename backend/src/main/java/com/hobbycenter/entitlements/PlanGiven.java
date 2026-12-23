package com.hobbycenter.entitlements;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Evento: el equipo ha dado, alargado o quitado un plan, o ha terminado uno dado a mano (ADR-266). Lo que
 * paga la persona lo cuenta Billing con sus propios eventos.
 *
 * @param plan nombre del plan en cada idioma: el nuevo o, si se quita, el que se tenía
 * @param endsAt hasta cuándo; null = sin fecha de fin
 */
public record PlanGiven(UUID userId, Change change, Map<String, String> plan, Instant endsAt) {

	public enum Change {

		STARTED, DATE_CHANGED, ENDED

	}

}
