package com.hobbycenter.entitlements.web;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.entitlements.EntitlementService.EffectiveEntitlements;
import com.hobbycenter.entitlements.EntitlementService.Grant;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/v1")
class EntitlementsController {

	private final EntitlementService entitlements;

	private final JdbcClient jdbc;

	EntitlementsController(EntitlementService entitlements, JdbcClient jdbc) {
		this.entitlements = entitlements;
		this.jdbc = jdbc;
	}

	@GetMapping("/me/entitlements")
	EffectiveEntitlements myEntitlements() {
		return entitlements.effective(CurrentUser.id());
	}

	record AdminUserEntitlements(EffectiveEntitlements effective, List<Grant> grants) {
	}

	@GetMapping("/admin/users/{userId}/entitlements")
	@PreAuthorize("hasAuthority('admin.user.read')")
	AdminUserEntitlements userEntitlements(@PathVariable UUID userId) {
		return new AdminUserEntitlements(entitlements.effective(userId), entitlements.grants(userId));
	}

	record GrantRequest(@NotBlank String featureKey, boolean enabled, @PositiveOrZero Long limit, Instant validUntil,
			@Size(max = 255) String reason) {
	}

	@PostMapping("/admin/users/{userId}/entitlements")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('admin.entitlement.grant')")
	AdminUserEntitlements grantEntitlement(@PathVariable UUID userId, @Valid @RequestBody GrantRequest request) {
		entitlements.grant(userId, request.featureKey(), request.enabled(), request.limit(), request.validUntil(),
				request.reason(), CurrentUser.id());
		return userEntitlements(userId);
	}

	/** «Desbloquear todo»: todas las features sin límites (ADR-319). */
	@org.springframework.web.bind.annotation.PutMapping("/admin/users/{userId}/entitlements/all")
	@PreAuthorize("hasAuthority('admin.entitlement.grant')")
	AdminUserEntitlements unlockEverything(@PathVariable UUID userId) {
		entitlements.unlockAll(userId, CurrentUser.id());
		return userEntitlements(userId);
	}

	/** Deshace «Desbloquear todo»; el plan y las concesiones sueltas se quedan. */
	@org.springframework.web.bind.annotation.DeleteMapping("/admin/users/{userId}/entitlements/all")
	@PreAuthorize("hasAuthority('admin.entitlement.grant')")
	AdminUserEntitlements lockAgain(@PathVariable UUID userId) {
		entitlements.undoUnlockAll(userId, CurrentUser.id());
		return userEntitlements(userId);
	}

	/**
	 * @param plan código del plan (FREE, PREMIUM…)
	 * @param endsAt fin del plan de pago (null = sin fin); se ignora para el gratuito
	 */
	record SubscriptionRequest(@NotBlank String plan, Instant endsAt) {
	}

	@GetMapping("/admin/users/{userId}/subscription")
	@PreAuthorize("hasAuthority('admin.user.read')")
	EntitlementService.Subscription getUserSubscription(@PathVariable UUID userId) {
		return entitlements.subscription(userId);
	}

	/**
	 * Cambia el plan de un usuario a mano (dar Premium, alargarlo o quitarlo). Un plan de pago
	 * dado así es {@code MANUAL} y termina solo en {@code endsAt}. Si el usuario paga con Stripe,
	 * su siguiente webhook puede volver a cambiarlo.
	 */
	@org.springframework.web.bind.annotation.PutMapping("/admin/users/{userId}/subscription")
	@PreAuthorize("hasAuthority('admin.entitlement.grant')")
	EntitlementService.Subscription updateUserSubscription(@PathVariable UUID userId,
			@Valid @RequestBody SubscriptionRequest request) {
		Boolean exists = jdbc.sql("SELECT count(*) > 0 FROM plans WHERE code = :code AND active")
			.param("code", request.plan())
			.query(Boolean.class)
			.single();
		if (!exists) {
			throw com.hobbycenter.shared.web.ApiException.badRequest("validation", "plan: unknown or inactive");
		}
		if ("FREE".equals(request.plan())) {
			entitlements.changePlan(userId, "FREE", null);
		}
		else {
			if (request.endsAt() != null && request.endsAt().isBefore(Instant.now())) {
				throw com.hobbycenter.shared.web.ApiException.badRequest("validation", "endsAt: must be in the future");
			}
			entitlements.changePlan(userId, request.plan(),
					new EntitlementService.PlanChange("MANUAL", "manual", null, request.endsAt()));
		}
		return entitlements.subscription(userId);
	}

	record PlanFeatureView(String key, String type, boolean enabled, Long limit) {
	}

	record PlanView(String code, boolean active, Integer priceMonthlyCents, Integer priceYearlyCents, String currency,
			List<PlanFeatureView> features) {
	}

	/**
	 * Plan visible al público (página Premium).
	 * @param name nombre en el idioma de la petición
	 * @param features lo que da el plan; {@code limit} null = sin límite
	 */
	record PublicPlanView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String name,
			Integer priceMonthlyCents, Integer priceYearlyCents, String currency,
			@Schema(requiredMode = REQUIRED) List<PlanFeatureView> features) {
	}

	/** Planes activos con precio y features, del gratuito al de pago. */
	@GetMapping("/plans")
	List<PublicPlanView> listPublicPlans() {
		return listPlans().stream()
			.filter(PlanView::active)
			.sorted(java.util.Comparator.comparing((PlanView p) -> p.priceMonthlyCents() == null ? 0 : p.priceMonthlyCents()))
			.map(p -> new PublicPlanView(p.code(), planName(p.code()), p.priceMonthlyCents(), p.priceYearlyCents(),
					p.currency(), p.features()))
			.toList();
	}

	private String planName(String code) {
		return jdbc.sql("SELECT name_i18n::text FROM plans WHERE code = :code")
			.param("code", code)
			.query(String.class)
			.optional()
			.map(json -> com.hobbycenter.shared.i18n.I18n.resolve(parse(json)))
			.orElse(code);
	}

	@SuppressWarnings("unchecked")
	private static java.util.Map<String, String> parse(String json) {
		return tools.jackson.databind.json.JsonMapper.builder().build().readValue(json, java.util.Map.class);
	}

	/**
	 * @param enabled el plan da la feature
	 * @param limit solo features LIMIT; null = sin límite
	 */
	record PlanFeatureRequest(boolean enabled, @PositiveOrZero Long limit) {
	}

	/**
	 * Cambia lo que da un plan para una feature (efecto inmediato para todos sus usuarios,
	 * ADR-022). Los precios no se editan aquí: van con los precios de Stripe (ADR-052).
	 */
	@org.springframework.web.bind.annotation.PutMapping("/admin/plans/{code}/features/{key}")
	@PreAuthorize("hasAuthority('admin.billing.write')")
	PlanView updatePlanFeature(@PathVariable String code, @PathVariable String key,
			@Valid @RequestBody PlanFeatureRequest request) {
		UUID planId = jdbc.sql("SELECT id FROM plans WHERE code = :code")
			.param("code", code)
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> com.hobbycenter.shared.web.ApiException.notFound("Plan"));
		record Feature(UUID id, String type) {
		}
		Feature feature = jdbc.sql("SELECT id, type FROM features WHERE key = :key")
			.param("key", key)
			.query((rs, n) -> new Feature(rs.getObject("id", UUID.class), rs.getString("type")))
			.optional()
			.orElseThrow(() -> com.hobbycenter.shared.web.ApiException.notFound("Feature"));
		if ("BOOLEAN".equals(feature.type()) && request.limit() != null) {
			throw com.hobbycenter.shared.web.ApiException.badRequest("validation", "limit: only for LIMIT features");
		}
		jdbc.sql("""
				INSERT INTO plan_features (plan_id, feature_id, enabled, limit_value) VALUES (:p, :f, :enabled, :limit)
				ON CONFLICT (plan_id, feature_id) DO UPDATE SET enabled = :enabled, limit_value = :limit
				""")
			.param("p", planId)
			.param("f", feature.id())
			.param("enabled", request.enabled())
			.param("limit", request.enabled() ? request.limit() : null)
			.update();
		return listPlans().stream().filter(p -> p.code().equals(code)).findFirst().orElseThrow();
	}

	record FeatureView(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) String type,
			String description) {
	}

	/** Catálogo de features (para añadir a un plan las que aún no da). */
	@GetMapping("/admin/features")
	@PreAuthorize("hasAuthority('admin.billing.read')")
	List<FeatureView> listFeatures() {
		return jdbc.sql("SELECT key, type, description FROM features ORDER BY key")
			.query((rs, n) -> new FeatureView(rs.getString(1), rs.getString(2), rs.getString(3)))
			.list();
	}

	@GetMapping("/admin/plans")
	@PreAuthorize("hasAuthority('admin.billing.read')")
	List<PlanView> listPlans() {
		return jdbc.sql("""
				SELECT id, code, active, price_monthly_cents, price_yearly_cents, currency
				FROM plans ORDER BY code
				""").query((rs, i) -> {
			UUID planId = rs.getObject("id", UUID.class);
			List<PlanFeatureView> features = jdbc.sql("""
					SELECT f.key, f.type, pf.enabled, pf.limit_value FROM plan_features pf
					JOIN features f ON f.id = pf.feature_id WHERE pf.plan_id = :planId ORDER BY f.key
					""")
				.param("planId", planId)
				.query((r, j) -> new PlanFeatureView(r.getString("key"), r.getString("type"), r.getBoolean("enabled"),
						(Long) r.getObject("limit_value")))
				.list();
			return new PlanView(rs.getString("code"), rs.getBoolean("active"),
					(Integer) rs.getObject("price_monthly_cents"), (Integer) rs.getObject("price_yearly_cents"),
					rs.getString("currency"), features);
		}).list();
	}

}
