package com.hobbycenter.entitlements.internal;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.Ids;
import com.hobbycenter.entitlements.EntitlementGranted;
import com.hobbycenter.entitlements.EntitlementRequiredException;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.entitlements.PlanGiven;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/**
 * Implementación sobre SQL directo: el modelo es pequeño y de solo lectura en el
 * camino caliente. Ver V3__entitlements.sql.
 */
@Service
@Transactional(readOnly = true)
class JdbcEntitlementService implements EntitlementService {

	static final String DEFAULT_PLAN = "FREE";

	/** Proveedor de lo que da el equipo a mano. */
	private static final String MANUAL = "MANUAL";

	private final JdbcClient jdbc;

	private final ApplicationEventPublisher events;

	JdbcEntitlementService(JdbcClient jdbc, ApplicationEventPublisher events) {
		this.jdbc = jdbc;
		this.events = events;
	}

	@Override
	public boolean has(UUID userId, String featureKey) {
		FeatureValue value = effective(userId).features().get(featureKey);
		return value != null && value.enabled();
	}

	@Override
	public java.util.Set<UUID> having(java.util.Collection<UUID> userIds, String featureKey) {
		if (userIds.isEmpty()) {
			return java.util.Set.of();
		}
		// Como effective(): lo último dado a la persona manda sobre su plan
		return java.util.Set.copyOf(jdbc.sql("""
				SELECT u.id FROM users u CROSS JOIN (SELECT id FROM features WHERE key = :key) f
				WHERE u.id IN (:ids) AND coalesce(
				  (SELECT ue.enabled FROM user_entitlements ue
				   WHERE ue.user_id = u.id AND ue.feature_id = f.id AND ue.valid_from <= now()
				     AND (ue.valid_until IS NULL OR ue.valid_until > now())
				   ORDER BY ue.created_at DESC LIMIT 1),
				  (SELECT pf.enabled FROM user_subscriptions s
				   JOIN plan_features pf ON pf.plan_id = s.plan_id AND pf.feature_id = f.id
				   WHERE s.user_id = u.id AND s.status = 'ACTIVE' LIMIT 1), false)
				""").param("key", featureKey).param("ids", userIds).query(UUID.class).list());
	}

	@Override
	public Long limit(UUID userId, String featureKey) {
		FeatureValue value = effective(userId).features().get(featureKey);
		if (value == null || !value.enabled()) {
			return 0L;
		}
		return value.limit();
	}

	@Override
	public void require(UUID userId, String featureKey) {
		if (!has(userId, featureKey)) {
			throw new EntitlementRequiredException(featureKey, null);
		}
	}

	@Override
	public void requireBelowLimit(UUID userId, String featureKey, long currentCount) {
		Long limit = limit(userId, featureKey);
		if (limit != null && currentCount >= limit) {
			throw new EntitlementRequiredException(featureKey, limit);
		}
	}

	@Override
	@Transactional
	public void assignDefaultPlan(UUID userId) {
		jdbc.sql("""
				INSERT INTO user_subscriptions (id, user_id, plan_id, status, created_by)
				SELECT :id, :userId, p.id, 'ACTIVE', :userId FROM plans p WHERE p.code = :plan
				ON CONFLICT DO NOTHING
				""")
			.param("id", Ids.newId())
			.param("userId", userId)
			.param("plan", DEFAULT_PLAN)
			.update();
	}

	@Override
	public EffectiveEntitlements effective(UUID userId) {
		// Todo en una consulta: se pregunta varias veces por pantalla (ADR-310)
		Map<String, FeatureValue> features = new LinkedHashMap<>();
		String[] plan = new String[1];
		// Todas las features salen; las que no da el plan, deshabilitadas. Lo dado a la persona (el
		// plan va en la posición 0) llega después y manda, lo último sobre lo anterior.
		jdbc.sql("""
				WITH sub AS (
				  SELECT s.plan_id, p.code FROM user_subscriptions s JOIN plans p ON p.id = s.plan_id
				  WHERE s.user_id = :userId AND s.status = 'ACTIVE'
				)
				SELECT (SELECT code FROM sub) AS plan, x.* FROM (
				  SELECT 0 AS place, NULL::timestamptz AS given_at, f.key, coalesce(pf.enabled, false) AS enabled,
				         CASE WHEN pf.plan_id IS NULL THEN 0 ELSE pf.limit_value END AS limit_value,
				         CASE WHEN pf.plan_id IS NULL THEN 'NONE' ELSE 'PLAN' END AS source
				  FROM features f LEFT JOIN plan_features pf ON pf.feature_id = f.id AND pf.plan_id = (SELECT plan_id FROM sub)
				  UNION ALL
				  SELECT 1, ue.created_at, f.key, ue.enabled, ue.limit_value, ue.source
				  FROM user_entitlements ue JOIN features f ON f.id = ue.feature_id
				  WHERE ue.user_id = :userId AND ue.valid_from <= now()
				    AND (ue.valid_until IS NULL OR ue.valid_until > now())
				) x ORDER BY x.place, x.given_at, x.key
				""").param("userId", userId).query(rs -> {
			plan[0] = rs.getString("plan");
			features.put(rs.getString("key"), new FeatureValue(rs.getBoolean("enabled"),
					(Long) rs.getObject("limit_value"), rs.getString("source")));
		});

		return new EffectiveEntitlements(plan[0], features);
	}

	@Override
	@Transactional
	public void grant(UUID userId, String featureKey, boolean enabled, Long limit, Instant validUntil, String reason,
			UUID grantedBy) {
		record Feature(UUID id, boolean counted, String es, String en) {
		}
		Feature feature = jdbc.sql("""
				SELECT id, type = 'LIMIT' AS counted, name_i18n ->> 'es' AS es, name_i18n ->> 'en' AS en
				FROM features WHERE key = :key
				""")
			.param("key", featureKey)
			.query(Feature.class)
			.optional()
			.orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "unknown-feature",
					"Unknown feature '" + featureKey + "'"));
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO user_entitlements (id, user_id, feature_id, enabled, limit_value, source, valid_until, reason, created_by)
				VALUES (:id, :userId, :featureId, :enabled, :limit, 'GRANT', :validUntil, :reason, :grantedBy)
				""")
			.param("id", id)
			.param("userId", userId)
			.param("featureId", feature.id())
			.param("enabled", enabled)
			.param("limit", limit)
			.param("validUntil", validUntil == null ? null : Timestamp.from(validUntil))
			.param("reason", reason)
			.param("grantedBy", grantedBy)
			.update();
		events.publishEvent(new EntitlementGranted(userId, featureKey, enabled, limit, validUntil, grantedBy,
				names(feature.es(), feature.en(), featureKey), feature.counted()));
	}

	/** Un solo aviso y una sola línea de auditoría, no una por feature. */
	private static final Map<String, String> EVERYTHING = Map.of("es", "todas las funciones, sin límites", "en",
			"every feature, with no limits");

	@Override
	@Transactional
	public void unlockAll(UUID userId, UUID grantedBy) {
		deleteUnlockAll(userId);
		for (UUID feature : jdbc.sql("SELECT id FROM features").query(UUID.class).list()) {
			jdbc.sql("""
					INSERT INTO user_entitlements (id, user_id, feature_id, enabled, limit_value, source, reason, created_by)
					VALUES (:id, :userId, :featureId, true, NULL, 'GRANT', :reason, :grantedBy)
					""")
				.param("id", Ids.newId())
				.param("userId", userId)
				.param("featureId", feature)
				.param("reason", UNLOCK_ALL)
				.param("grantedBy", grantedBy)
				.update();
		}
		events.publishEvent(new EntitlementGranted(userId, "*", true, null, null, grantedBy, EVERYTHING, false));
	}

	@Override
	@Transactional
	public void undoUnlockAll(UUID userId, UUID actorId) {
		if (deleteUnlockAll(userId) > 0) {
			events.publishEvent(new EntitlementGranted(userId, "*", false, null, null, actorId, EVERYTHING, false));
		}
	}

	private int deleteUnlockAll(UUID userId) {
		return jdbc.sql("DELETE FROM user_entitlements WHERE user_id = :u AND source = 'GRANT' AND reason = :reason")
			.param("u", userId)
			.param("reason", UNLOCK_ALL)
			.update();
	}

	@Override
	public List<Grant> grants(UUID userId) {
		return jdbc.sql("""
				SELECT ue.id, f.key, ue.enabled, ue.limit_value, ue.source, ue.valid_from, ue.valid_until, ue.reason
				FROM user_entitlements ue JOIN features f ON f.id = ue.feature_id
				WHERE ue.user_id = :userId ORDER BY ue.created_at DESC
				""").param("userId", userId).query((rs, i) -> new Grant(rs.getObject("id", UUID.class),
				rs.getString("key"), rs.getBoolean("enabled"), (Long) rs.getObject("limit_value"),
				rs.getString("source"), rs.getTimestamp("valid_from").toInstant(),
				rs.getTimestamp("valid_until") == null ? null : rs.getTimestamp("valid_until").toInstant(),
				rs.getString("reason")))
			.list();
	}

	@Override
	public Subscription subscription(UUID userId) {
		return jdbc.sql("""
				SELECT p.code, s.provider, s.started_at, s.ends_at FROM user_subscriptions s JOIN plans p ON p.id = s.plan_id
				WHERE s.user_id = :userId AND s.status = 'ACTIVE'
				""")
			.param("userId", userId)
			.query((rs, n) -> new Subscription(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(),
					rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()))
			.optional()
			.orElse(null);
	}

	@Override
	@Transactional
	public void changePlan(UUID userId, String planCode, PlanChange change) {
		UUID planId = jdbc.sql("SELECT id FROM plans WHERE code = :code")
			.param("code", planCode)
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> new IllegalArgumentException("Unknown plan: " + planCode));
		record Current(UUID id, UUID planId, String subscriptionId, boolean free, String provider, Instant endsAt) {
		}
		Current current = jdbc.sql("""
				SELECT s.id, s.plan_id, s.provider_subscription_id, p.code = :free AS free, s.provider, s.ends_at
				FROM user_subscriptions s JOIN plans p ON p.id = s.plan_id
				WHERE s.user_id = :userId AND s.status = 'ACTIVE' FOR UPDATE OF s
				""")
			.param("userId", userId)
			.param("free", DEFAULT_PLAN)
			.query((rs, n) -> new Current(rs.getObject("id", UUID.class), rs.getObject("plan_id", UUID.class),
					rs.getString("provider_subscription_id"), rs.getBoolean("free"), rs.getString("provider"),
					rs.getTimestamp("ends_at") == null ? null : rs.getTimestamp("ends_at").toInstant()))
			.optional()
			.orElse(null);
		String subscriptionId = change == null ? null : change.subscriptionId();
		Instant endsAt = change == null ? null : change.endsAt();
		// A mano, por alguien del equipo o al terminar lo que dio: lo que se paga lo cuenta Billing (ADR-266)
		boolean byTeam = change != null ? MANUAL.equals(change.provider())
				: current != null && (MANUAL.equals(current.provider())
						|| CurrentUser.idIfPresent().filter(id -> !id.equals(userId)).isPresent());
		if (current != null && current.planId().equals(planId)
				&& java.util.Objects.equals(current.subscriptionId(), subscriptionId)) {
			jdbc.sql("UPDATE user_subscriptions SET ends_at = :ends, updated_at = now() WHERE id = :id")
				.param("ends", endsAt == null ? null : java.sql.Timestamp.from(endsAt))
				.param("id", current.id())
				.update();
			if (byTeam && !current.free() && !java.util.Objects.equals(current.endsAt(), endsAt)) {
				events.publishEvent(new PlanGiven(userId, PlanGiven.Change.DATE_CHANGED, planName(planId), endsAt));
			}
			return;
		}
		if (current != null) {
			jdbc.sql("""
					UPDATE user_subscriptions SET status = :status, ends_at = now(), updated_at = now() WHERE id = :id
					""").param("status", current.free() ? "CANCELLED" : "EXPIRED").param("id", current.id()).update();
		}
		jdbc.sql("""
				INSERT INTO user_subscriptions (id, user_id, plan_id, status, ends_at, provider, provider_subscription_id,
				                                provider_customer_id, created_by)
				VALUES (:id, :userId, :planId, 'ACTIVE', :ends, :provider, :sub, :customer, :userId)
				""")
			.param("id", Ids.newId())
			.param("userId", userId)
			.param("planId", planId)
			.param("ends", endsAt == null ? null : java.sql.Timestamp.from(endsAt))
			.param("provider", change == null ? null : change.provider())
			.param("sub", subscriptionId)
			.param("customer", change == null ? null : change.customerId())
			.update();
		if (!byTeam) {
			return;
		}
		if (!DEFAULT_PLAN.equals(planCode)) {
			events.publishEvent(new PlanGiven(userId, PlanGiven.Change.STARTED, planName(planId), endsAt));
		}
		else if (!current.free()) {
			events.publishEvent(new PlanGiven(userId, PlanGiven.Change.ENDED, planName(current.planId()), null));
		}
	}

	private Map<String, String> planName(UUID planId) {
		return jdbc.sql("SELECT name_i18n ->> 'es', name_i18n ->> 'en', code FROM plans WHERE id = :id")
			.param("id", planId)
			.query((rs, n) -> names(rs.getString(1), rs.getString(2), rs.getString(3)))
			.single();
	}

	private static Map<String, String> names(String es, String en, String code) {
		String name = es != null ? es : code;
		return Map.of("es", name, "en", en != null ? en : name);
	}

}
