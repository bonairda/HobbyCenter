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

	/**
	 * Cambia el plan activo (Billing, Fase 14): la suscripción activa anterior se cierra
	 * ({@code CANCELLED} si era gratuita, {@code EXPIRED} si era de pago) y se abre la nueva.
	 * Si el plan y la suscripción del proveedor son los mismos, solo actualiza la fecha de
	 * fin. El usuario siempre conserva una única suscripción activa.
	 * @param change datos del proveedor; null para volver al plan gratuito
	 */
	void changePlan(UUID userId, String planCode, PlanChange change);

	/**
	 * @param endsAt fin del periodo pagado (renovación o fin si se canceló)
	 */
	record PlanChange(String provider, String subscriptionId, String customerId, Instant endsAt) {
	}

	/** Suscripción activa (plan, proveedor y fin); null si no tiene ninguna. */
	Subscription subscription(UUID userId);

	/**
	 * @param provider STRIPE, MANUAL (dada por administración) o null (plan gratuito)
	 * @param endsAt fin del periodo; null = sin fin
	 */
	record Subscription(@Schema(requiredMode = REQUIRED) String plan, String provider,
			@Schema(requiredMode = REQUIRED) Instant startedAt, Instant endsAt) {
	}

	/** De esas personas, las que tienen la ventaja: para listas, sin preguntar una a una (ADR-342). */
	java.util.Set<UUID> having(java.util.Collection<UUID> userIds, String featureKey);

	/** Concesión manual (admin) o promoción. */
	void grant(UUID userId, String featureKey, boolean enabled, Long limit, Instant validUntil, String reason,
			UUID grantedBy);

	List<Grant> grants(UUID userId);

	/** Motivo de lo concedido con «Desbloquear todo»: así se puede quitar de una vez (ADR-319). */
	String UNLOCK_ALL = "unlock-all";

	/** Todas las features, sin límites, para una persona. Repetirlo añade las que falten. */
	void unlockAll(UUID userId, UUID grantedBy);

	/** Quita lo que dio {@link #unlockAll}; el plan y las concesiones sueltas se quedan. */
	void undoUnlockAll(UUID userId, UUID actorId);

	record Grant(UUID id, String featureKey, boolean enabled, Long limit, String source, Instant validFrom,
			Instant validUntil, String reason) {
	}

}
