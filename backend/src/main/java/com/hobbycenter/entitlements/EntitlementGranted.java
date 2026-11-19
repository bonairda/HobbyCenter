package com.hobbycenter.entitlements;

import java.time.Instant;
import java.util.UUID;

/** Evento: un administrador concedió (o retiró) una feature a un usuario. */
public record EntitlementGranted(UUID userId, String featureKey, boolean enabled, Long limit, Instant validUntil,
		UUID grantedBy) {
}
