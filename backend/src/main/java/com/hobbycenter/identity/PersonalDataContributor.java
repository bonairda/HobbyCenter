package com.hobbycenter.identity;

import java.util.UUID;

/**
 * Aportación de un módulo a la exportación de datos personales (RGPD). Identity reúne
 * todas las implementaciones en {@code POST /me/export}; cada módulo exporta solo lo
 * suyo. El borrado lo hace cada módulo al recibir
 * {@link com.hobbycenter.identity.events.IdentityEvents.UserAnonymized}.
 */
public interface PersonalDataContributor {

	/** Clave de la sección en el JSON exportado. */
	String section();

	/** Datos del usuario (mapas, listas y valores serializables a JSON). */
	Object export(UUID userId);

}
