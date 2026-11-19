package com.hobbycenter.entitlements;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * API pública de Entitlements. Efectivo = features del plan activo + concesiones
 * vigentes (una concesión prevalece sobre el plan para esa feature).
 */
public interface EntitlementService {

	/** ¿Tiene el usuario la feature habilitada? */
	boolean has(UUID userId, String featureKey);

	/**
	 * Límite efectivo de una feature de tipo LIMIT. {@code null} = ilimitado. Si la
	 * feature no está habilitada devuelve 0.
	 */
	Long limit(UUID userId, String featureKey);

	/** Lanza {@link EntitlementRequiredException} si no tiene la feature. */
	void require(UUID userId, String featureKey);

	/**
	 * Lanza {@link EntitlementRequiredException} si añadir uno más superaría el
	 * límite ({@code currentCount >= limit}).
	 */
	void requireBelowLimit(UUID userId, String featureKey, long currentCount);

	/** Asigna el plan FREE a un usuario nuevo. Idempotente. */
	void assignDefaultPlan(UUID userId);

	EffectiveEntitlements effective(UUID userId);

	record EffectiveEntitlements(String plan, @Schema(requiredMode = REQUIRED) Map<String, FeatureValue> features) {
	}

	/** {@code limit} null = ilimitado. {@code source}: PLAN, GRANT, PROMOTION o NONE. */
	record FeatureValue(@Schema(requiredMode = REQUIRED) boolean enabled, Long limit,
			@Schema(requiredMode = REQUIRED) String source) {
	}

	/** Concesión manual (admin) o promoción. */
	void grant(UUID userId, String featureKey, boolean enabled, Long limit, Instant validUntil, String reason,
			UUID grantedBy);

	List<Grant> grants(UUID userId);

	record Grant(UUID id, String featureKey, boolean enabled, Long limit, String source, Instant validFrom,
			Instant validUntil, String reason) {
	}

}
