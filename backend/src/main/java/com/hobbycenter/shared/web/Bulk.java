package com.hobbycenter.shared.web;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Acciones en bloque del panel (ADR-088): se aplican una a una, cada una con su transacción y
 * su registro en la auditoría, y un fallo no detiene el resto.
 */
public final class Bulk {

	/** Máximo de elementos por petición. */
	public static final int MAX = 100;

	private Bulk() {
	}

	/**
	 * @param error código del problema ({@code ApiException.type()}) si falló
	 */
	public record BulkOutcome(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) boolean ok,
			String error) {
	}

	/** Aplica {@code action} a cada id (sin repetidos, 1-100) y devuelve el resultado de cada uno. */
	public static List<BulkOutcome> run(List<UUID> ids, Consumer<UUID> action) {
		List<UUID> unique = ids == null ? List.of() : List.copyOf(new LinkedHashSet<>(ids));
		if (unique.isEmpty() || unique.size() > MAX) {
			throw ApiException.badRequest("validation", "ids: between 1 and " + MAX);
		}
		List<BulkOutcome> out = new ArrayList<>();
		for (UUID id : unique) {
			try {
				action.accept(id);
				out.add(new BulkOutcome(id, true, null));
			}
			catch (ApiException ex) {
				out.add(new BulkOutcome(id, false, ex.type()));
			}
		}
		return out;
	}

}
