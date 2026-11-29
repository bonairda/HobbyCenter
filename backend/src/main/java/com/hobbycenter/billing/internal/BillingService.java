package com.hobbycenter.billing.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.billing.BillingEvents.PremiumEnded;
import com.hobbycenter.billing.BillingEvents.PremiumPaymentFailed;
import com.hobbycenter.billing.BillingEvents.PremiumStarted;
import com.hobbycenter.billing.BillingEvents.PremiumTrialEnding;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.entitlements.EntitlementService.PlanChange;
import com.hobbycenter.identity.UserContacts;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;

/**
 * Suscripción Premium con Stripe (ADR-052): Checkout para darse de alta (con prueba
 * gratuita la primera vez), Customer Portal para gestionarla y webhooks que mantienen una
 * copia del estado y cambian el plan en Entitlements. Mientras Stripe reintenta un cobro
 * fallido ({@code past_due}) se conserva Premium; al cancelarse o quedar impagada se vuelve
 * al plan gratuito.
 */
@Service
class BillingService {

	private static final Logger log = LoggerFactory.getLogger(BillingService.class);

	static final String PREMIUM = "PREMIUM";

	/** Plan de las tiendas (ADR-077): todo lo de Premium más las ventajas de tienda. */
	static final String SHOP_PRO = "SHOP_PRO";

	static final String FREE = "FREE";

	/** Estados de Stripe en los que se mantiene Premium. */
	private static final Set<String> LIVE = Set.of("trialing", "active", "past_due");

	private final BillingProperties props;

	private final StripeClient stripe;

	private final JdbcClient jdbc;

	private final EntitlementService entitlements;

	private final UserContacts contacts;

	private final Clock clock;

	private final ApplicationEventPublisher events;

	BillingService(BillingProperties props, StripeClient stripe, JdbcClient jdbc, EntitlementService entitlements,
			UserContacts contacts, Clock clock, ApplicationEventPublisher events) {
		this.events = events;
		this.props = props;
		this.stripe = stripe;
		this.jdbc = jdbc;
		this.entitlements = entitlements;
		this.contacts = contacts;
		this.clock = clock;
	}

	/**
	 * Suscripción del usuario.
	 * @param billingEnabled los pagos están configurados
	 * @param status estado en Stripe ({@code trialing}, {@code active}, {@code past_due}…); null sin suscripción
	 * @param interval {@code month} o {@code year}
	 * @param currentPeriodEnd próxima renovación (o fin, si se canceló)
	 * @param trialAvailable aún puede disfrutar la prueba gratuita
	 * @param promotionUntil fin de la promoción de fundador (o de otra promoción con ventajas Premium)
	 */
	record SubscriptionView(@Schema(requiredMode = REQUIRED) String plan,
			@Schema(requiredMode = REQUIRED) boolean billingEnabled, String status, String interval,
			Instant currentPeriodEnd, @Schema(requiredMode = REQUIRED) boolean cancelAtPeriodEnd, Instant trialEnd,
			@Schema(requiredMode = REQUIRED) boolean trialAvailable, @Schema(requiredMode = REQUIRED) int trialDays,
			Instant promotionUntil, @Schema(requiredMode = REQUIRED) boolean canManage,
			@Schema(requiredMode = REQUIRED) boolean grantedByAdmin, Instant grantedUntil) {
	}

	record Customer(String customerId, boolean trialUsed) {
	}

	record Subscription(String id, String status, String interval, Instant currentPeriodEnd, boolean cancelAtPeriodEnd,
			Instant trialEnd) {
	}

	@Transactional(readOnly = true)
	SubscriptionView view(UUID userId) {
		String plan = Optional.ofNullable(entitlements.effective(userId).plan()).orElse(FREE);
		Optional<Customer> customer = customer(userId);
		Optional<Subscription> sub = latest(userId);
		Instant promotion = entitlements.grants(userId)
			.stream()
			.filter(g -> "PROMOTION".equals(g.source()) && g.validUntil() != null && g.validUntil().isAfter(clock.instant()))
			.map(EntitlementService.Grant::validUntil)
			.max(Comparator.naturalOrder())
			.orElse(null);
		// Premium dado a mano por administración (ADR-069): sin Stripe, con su fecha de fin
		EntitlementService.Subscription active = entitlements.subscription(userId);
		EntitlementService.Subscription manual = active != null && "MANUAL".equals(active.provider()) ? active : null;
		return new SubscriptionView(plan, props.enabled(), sub.map(Subscription::status).orElse(null),
				sub.map(Subscription::interval).orElse(null), sub.map(Subscription::currentPeriodEnd).orElse(null),
				sub.map(Subscription::cancelAtPeriodEnd).orElse(false), sub.map(Subscription::trialEnd).orElse(null),
				props.trialDays() > 0 && customer.map(c -> !c.trialUsed()).orElse(true), props.trialDays(), promotion,
				props.enabled() && customer.isPresent(), manual != null, manual == null ? null : manual.endsAt());
	}

	/** Sesión de Stripe Checkout para suscribirse; devuelve la URL a la que ir. */
	@Transactional(readOnly = true)
	String checkout(UUID userId, String interval, String plan) {
		requireEnabled();
		boolean shop = SHOP_PRO.equals(plan);
		if (plan != null && !shop && !PREMIUM.equals(plan)) {
			throw ApiException.badRequest("validation", "plan: PREMIUM or SHOP_PRO");
		}
		String price = "year".equals(interval) ? (shop ? props.shopPriceYearly() : props.priceYearly())
				: "month".equals(interval) ? (shop ? props.shopPriceMonthly() : props.priceMonthly()) : null;
		if (price == null || price.isBlank()) {
			throw ApiException.badRequest("validation", "interval: month or year (with a configured price)");
		}
		if (latest(userId).map(s -> LIVE.contains(s.status())).orElse(false)) {
			throw ApiException.conflict("already-subscribed", "You already have an active subscription");
		}
		Optional<Customer> customer = customer(userId);
		Map<String, String> form = StripeClient.form();
		form.put("mode", "subscription");
		form.put("line_items[0][price]", price);
		form.put("line_items[0][quantity]", "1");
		form.put("success_url", props.frontendUrl() + "/settings/subscription?checkout=success");
		form.put("cancel_url", props.frontendUrl() + (shop ? "/shops/pro" : "/premium") + "?checkout=cancelled");
		form.put("client_reference_id", userId.toString());
		form.put("metadata[user_id]", userId.toString());
		form.put("subscription_data[metadata][user_id]", userId.toString());
		form.put("subscription_data[metadata][plan]", shop ? SHOP_PRO : PREMIUM);
		form.put("allow_promotion_codes", "true");
		if (props.automaticTax()) {
			form.put("automatic_tax[enabled]", "true");
			form.put("billing_address_collection", "required");
		}
		if (customer.isPresent()) {
			form.put("customer", customer.get().customerId());
			if (props.automaticTax()) {
				form.put("customer_update[address]", "auto");
				form.put("customer_update[name]", "auto");
			}
		}
		else {
			contacts.contact(userId).ifPresent(c -> form.put("customer_email", c.email()));
		}
		if (props.trialDays() > 0 && customer.map(c -> !c.trialUsed()).orElse(true)) {
			form.put("subscription_data[trial_period_days]", String.valueOf(props.trialDays()));
		}
		JsonNode session = stripe.post("/v1/checkout/sessions", form);
		return requireUrl(session);
	}

	/** Sesión del Customer Portal (cambiar tarjeta, plan anual, cancelar, facturas). */
	@Transactional(readOnly = true)
	String portal(UUID userId) {
		requireEnabled();
		Customer customer = customer(userId)
			.orElseThrow(() -> ApiException.notFound("Subscription"));
		Map<String, String> form = StripeClient.form();
		form.put("customer", customer.customerId());
		form.put("return_url", props.frontendUrl() + "/settings/subscription");
		return requireUrl(stripe.post("/v1/billing_portal/sessions", form));
	}

	// --- Administración ------------------------------------------------------------------------

	/**
	 * Suscripción en administración.
	 * @param username null si la cuenta ya no existe
	 */
	record AdminSubscriptionView(@Schema(requiredMode = REQUIRED) String id, String username, String email,
			@Schema(requiredMode = REQUIRED) String status, String interval, Instant currentPeriodEnd,
			@Schema(requiredMode = REQUIRED) boolean cancelAtPeriodEnd, Instant trialEnd,
			@Schema(requiredMode = REQUIRED) Instant updatedAt) {
	}

	/** Recuento por estado de Stripe (todas las suscripciones). */
	record SubscriptionCountView(@Schema(requiredMode = REQUIRED) String status,
			@Schema(requiredMode = REQUIRED) long count) {
	}

	record AdminSubscriptionsView(@Schema(requiredMode = REQUIRED) List<SubscriptionCountView> counts,
			@Schema(requiredMode = REQUIRED) List<AdminSubscriptionView> content, @Schema(requiredMode = REQUIRED) int page,
			@Schema(requiredMode = REQUIRED) int size, @Schema(requiredMode = REQUIRED) long totalElements,
			@Schema(requiredMode = REQUIRED) int totalPages) {
	}

	private record AdminRow(String id, UUID userId, String status, String interval, Instant end, boolean cancel,
			Instant trial, Instant updated) {
	}

	@Transactional(readOnly = true)
	AdminSubscriptionsView adminList(String status, int page, int size) {
		int p = Math.max(page, 0);
		int s = Math.clamp(size, 1, 100);
		boolean filtered = status != null && !status.isBlank();
		String where = filtered ? " WHERE status = :status" : "";
		var count = jdbc.sql("SELECT count(*) FROM billing_subscriptions" + where);
		var select = jdbc.sql("SELECT id, user_id, status, billing_interval, current_period_end, cancel_at_period_end, "
				+ "trial_end, updated_at FROM billing_subscriptions" + where
				+ " ORDER BY updated_at DESC LIMIT :limit OFFSET :offset")
			.param("limit", s)
			.param("offset", (long) p * s);
		if (filtered) {
			count = count.param("status", status);
			select = select.param("status", status);
		}
		long total = count.query(Long.class).single();
		List<AdminRow> rows = select.query((rs, n) -> new AdminRow(rs.getString(1), rs.getObject(2, UUID.class),
				rs.getString(3), rs.getString(4), instant(rs.getTimestamp(5)), rs.getBoolean(6),
				instant(rs.getTimestamp(7)), instant(rs.getTimestamp(8))))
			.list();
		Map<UUID, UserContacts.Contact> people = contacts.contacts(rows.stream().map(AdminRow::userId).toList());
		List<AdminSubscriptionView> content = rows.stream().map(r -> {
			UserContacts.Contact c = people.get(r.userId());
			return new AdminSubscriptionView(r.id(), c == null ? null : c.username(), c == null ? null : c.email(),
					r.status(), r.interval(), r.end(), r.cancel(), r.trial(), r.updated());
		}).toList();
		List<SubscriptionCountView> counts = jdbc
			.sql("SELECT status, count(*) FROM billing_subscriptions GROUP BY status ORDER BY 2 DESC, 1")
			.query((rs, n) -> new SubscriptionCountView(rs.getString(1), rs.getLong(2)))
			.list();
		return new AdminSubscriptionsView(counts, content, p, s, total, (int) Math.ceil(total / (double) s));
	}

	// --- Webhooks ------------------------------------------------------------------------------

	/** Procesa un evento firmado de Stripe; los repetidos se ignoran. */
	@Transactional
	void webhook(String payload, String signature) {
		if (!stripe.validSignature(payload, signature, clock.instant())) {
			throw ApiException.badRequest("invalid-signature", "Invalid Stripe signature");
		}
		JsonNode event = stripe.parse(payload);
		String id = event.path("id").asString("");
		String type = event.path("type").asString("");
		if (id.isBlank()) {
			throw ApiException.badRequest("validation", "Event without id");
		}
		int fresh = jdbc.sql("INSERT INTO billing_events (id, type) VALUES (:id, :type) ON CONFLICT DO NOTHING")
			.param("id", id)
			.param("type", type)
			.update();
		if (fresh == 0) {
			return;
		}
		JsonNode object = event.path("data").path("object");
		switch (type) {
			case "checkout.session.completed" -> checkoutCompleted(object);
			case "customer.subscription.created", "customer.subscription.updated", "customer.subscription.deleted",
					"customer.subscription.paused", "customer.subscription.resumed" ->
				apply(object);
			case "customer.subscription.trial_will_end" -> trialWillEnd(object);
			default -> log.debug("Stripe event {} ignored", type);
		}
	}

	private void checkoutCompleted(JsonNode session) {
		UUID userId = uuid(session.path("client_reference_id").asString(""));
		String customerId = session.path("customer").asString("");
		if (userId == null || customerId.isBlank()) {
			log.warn("Checkout session {} without user or customer", session.path("id").asString(""));
			return;
		}
		saveCustomer(userId, customerId);
		String subscriptionId = session.path("subscription").asString("");
		if (!subscriptionId.isBlank()) {
			apply(stripe.get("/v1/subscriptions/" + subscriptionId));
		}
	}

	private void trialWillEnd(JsonNode sub) {
		UUID userId = userOf(sub);
		if (userId != null && "trialing".equals(sub.path("status").asString(""))) {
			events.publishEvent(new PremiumTrialEnding(userId, epoch(sub.path("trial_end"))));
		}
	}

	private UUID userOf(JsonNode sub) {
		UUID userId = uuid(sub.path("metadata").path("user_id").asString(""));
		if (userId != null) {
			return userId;
		}
		return jdbc.sql("SELECT user_id FROM billing_customers WHERE stripe_customer_id = :c")
			.param("c", sub.path("customer").asString(""))
			.query(UUID.class)
			.optional()
			.orElse(null);
	}

	/** Copia el estado de la suscripción y cambia el plan si hace falta. */
	private void apply(JsonNode sub) {
		String subscriptionId = sub.path("id").asString("");
		String customerId = sub.path("customer").asString("");
		UUID userId = userOf(sub);
		if (userId == null || subscriptionId.isBlank()) {
			log.warn("Stripe subscription {} without a known user", subscriptionId);
			return;
		}
		saveCustomer(userId, customerId);
		String status = sub.path("status").asString("");
		String previous = jdbc.sql("SELECT status FROM billing_subscriptions WHERE id = :id")
			.param("id", subscriptionId)
			.query(String.class)
			.optional()
			.orElse(null);
		String currentPlan = entitlements.effective(userId).plan();
		boolean wasPremium = PREMIUM.equals(currentPlan) || SHOP_PRO.equals(currentPlan);
		String plan = SHOP_PRO.equals(sub.path("metadata").path("plan").asString("")) ? SHOP_PRO : PREMIUM;
		JsonNode item = sub.path("items").path("data").path(0);
		Instant periodEnd = epoch(sub.has("current_period_end") ? sub.path("current_period_end")
				: item.path("current_period_end"));
		Instant trialEnd = epoch(sub.path("trial_end"));
		jdbc.sql("""
				INSERT INTO billing_subscriptions (id, user_id, stripe_customer_id, status, billing_interval,
				                                   current_period_end, cancel_at_period_end, trial_end)
				VALUES (:id, :user, :customer, :status, :interval, :end, :cancel, :trial)
				ON CONFLICT (id) DO UPDATE SET status = :status, billing_interval = :interval, current_period_end = :end,
				       cancel_at_period_end = :cancel, trial_end = :trial, updated_at = now()
				""")
			.param("id", subscriptionId)
			.param("user", userId)
			.param("customer", customerId)
			.param("status", status)
			.param("interval", blankToNull(item.path("price").path("recurring").path("interval").asString("")))
			.param("end", ts(periodEnd))
			.param("cancel", sub.path("cancel_at_period_end").asBoolean(false))
			.param("trial", ts(trialEnd))
			.update();
		if ("trialing".equals(status) || trialEnd != null) {
			jdbc.sql("UPDATE billing_customers SET trial_used = true, updated_at = now() WHERE user_id = :u")
				.param("u", userId)
				.update();
		}
		if (LIVE.contains(status)) {
			entitlements.changePlan(userId, plan, new PlanChange("STRIPE", subscriptionId, customerId, periodEnd));
			if (!wasPremium) {
				events.publishEvent(new PremiumStarted(userId, "trialing".equals(status) ? trialEnd : null));
			}
			if ("past_due".equals(status) && !"past_due".equals(previous)) {
				events.publishEvent(new PremiumPaymentFailed(userId));
			}
		}
		else if (!"incomplete".equals(status)) {
			// canceled, unpaid, incomplete_expired, paused: vuelve al gratuito si no tiene otra viva
			boolean otherLive = jdbc.sql("""
					SELECT count(*) > 0 FROM billing_subscriptions
					WHERE user_id = :u AND id <> :id AND status IN ('trialing', 'active', 'past_due')
					""").param("u", userId).param("id", subscriptionId).query(Boolean.class).single();
			if (!otherLive && wasPremium) {
				entitlements.changePlan(userId, FREE, null);
				events.publishEvent(new PremiumEnded(userId));
			}
		}
	}

	// --- Utilidades ----------------------------------------------------------------------------

	private void saveCustomer(UUID userId, String customerId) {
		if (customerId.isBlank()) {
			return;
		}
		jdbc.sql("""
				INSERT INTO billing_customers (user_id, stripe_customer_id) VALUES (:u, :c)
				ON CONFLICT (user_id) DO UPDATE SET stripe_customer_id = :c, updated_at = now()
				""").param("u", userId).param("c", customerId).update();
	}

	private Optional<Customer> customer(UUID userId) {
		return jdbc.sql("SELECT stripe_customer_id, trial_used FROM billing_customers WHERE user_id = :u")
			.param("u", userId)
			.query((rs, n) -> new Customer(rs.getString(1), rs.getBoolean(2)))
			.optional();
	}

	private Optional<Subscription> latest(UUID userId) {
		return jdbc.sql("""
				SELECT id, status, billing_interval, current_period_end, cancel_at_period_end, trial_end
				FROM billing_subscriptions WHERE user_id = :u
				ORDER BY (status IN ('trialing', 'active', 'past_due')) DESC, updated_at DESC LIMIT 1
				""")
			.param("u", userId)
			.query((rs, n) -> new Subscription(rs.getString(1), rs.getString(2), rs.getString(3), instant(rs.getTimestamp(4)),
					rs.getBoolean(5), instant(rs.getTimestamp(6))))
			.optional();
	}

	private void requireEnabled() {
		if (!props.enabled()) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "billing-unavailable", "Payments are not enabled");
		}
	}

	private static String requireUrl(JsonNode session) {
		String url = session.path("url").asString("");
		if (!url.startsWith("https://") && !url.startsWith("http://")) {
			throw new ApiException(HttpStatus.BAD_GATEWAY, "billing-unavailable", "Stripe returned no URL");
		}
		return url;
	}

	private static Instant epoch(JsonNode n) {
		return n.isNumber() ? Instant.ofEpochSecond(n.asLong()) : null;
	}

	private static Timestamp ts(Instant i) {
		return i == null ? null : Timestamp.from(i);
	}

	private static Instant instant(Timestamp t) {
		return t == null ? null : t.toInstant();
	}

	private static UUID uuid(String s) {
		try {
			return s.isBlank() ? null : UUID.fromString(s);
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s;
	}

}
