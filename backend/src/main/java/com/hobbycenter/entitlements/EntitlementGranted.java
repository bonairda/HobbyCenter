package com.hobbycenter.entitlements;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Evento: un administrador concedió (o retiró) una feature a un usuario.
 *
 * @param name nombre de la feature en cada idioma
 * @param counted la feature es un límite ({@code limit} null = sin límite)
 */
public record EntitlementGranted(UUID userId, String featureKey, boolean enabled, Long limit, Instant validUntil,
		UUID grantedBy, Map<String, String> name, boolean counted) {
}
