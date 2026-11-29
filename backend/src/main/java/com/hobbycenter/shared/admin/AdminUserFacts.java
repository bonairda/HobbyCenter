package com.hobbycenter.shared.admin;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Lo que ha hecho una persona, para su ficha en el panel (ADR-089): cada módulo cuenta lo suyo
 * con sus tablas, como {@link AdminMetrics}.
 */
public interface AdminUserFacts {

	List<AdminUserFact> facts(UUID userId);

	/**
	 * @param key clave de texto ({@code admin.person.facts.<key>})
	 * @param route pantalla donde verlo (puede usar {@code :username})
	 */
	record AdminUserFact(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) long value,
			String icon, String route, @Schema(requiredMode = REQUIRED) int order) {
	}

}
