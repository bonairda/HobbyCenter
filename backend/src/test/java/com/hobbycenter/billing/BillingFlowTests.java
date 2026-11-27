package com.hobbycenter.billing;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Fase 14: planes públicos, Stripe Checkout y Customer Portal contra un Stripe falso, y
 * webhooks firmados que activan y quitan Premium con sus ventajas.
 */
@IntegrationTest
class BillingFlowTests {

	static final String WEBHOOK_SECRET = "whsec_test_secret";

	static HttpServer stripe;

	/** Último formulario recibido por endpoint. */
	static final Map<String, String> forms = new ConcurrentHashMap<>();

	@BeforeAll
	static void start() throws IOException {
		stripe = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		stripe.createContext("/v1/checkout/sessions", ex -> {
			forms.put("checkout", body(ex));
			reply(ex, 200, "{\"id\":\"cs_test_1\",\"url\":\"https://checkout.stripe.test/c/cs_test_1\"}");
		});
		stripe.createContext("/v1/billing_portal/sessions", ex -> {
			forms.put("portal", body(ex));
			reply(ex, 200, "{\"id\":\"bps_1\",\"url\":\"https://billing.stripe.test/p/bps_1\"}");
		});
		stripe.createContext("/v1/subscriptions/", ex -> reply(ex, 200, subscription("trialing", false, null)));
		stripe.start();
	}

	@AfterAll
	static void stop() {
		stripe.stop(0);
	}

	@DynamicPropertySource
	static void props(DynamicPropertyRegistry registry) {
		registry.add("hobbycenter.billing.secret-key", () -> "sk_test_fake");
		registry.add("hobbycenter.billing.webhook-secret", () -> WEBHOOK_SECRET);
		registry.add("hobbycenter.billing.price-monthly", () -> "price_month");
		registry.add("hobbycenter.billing.price-yearly", () -> "price_year");
		registry.add("hobbycenter.billing.api-url", () -> "http://127.0.0.1:" + stripe.getAddress().getPort());
	}

	static String userId = "";

	static String subscription(String status, boolean cancelAtPeriodEnd, String userIdOverride) {
		long end = Instant.now().plusSeconds(14 * 86400).getEpochSecond();
		return """
				{"id":"sub_1","object":"subscription","customer":"cus_1","status":"%s","cancel_at_period_end":%s,
				 "trial_end":%d,"metadata":{"user_id":"%s"},
				 "items":{"data":[{"current_period_end":%d,"price":{"id":"price_month","recurring":{"interval":"month"}}}]}}
				""".formatted(status, cancelAtPeriodEnd, end, userIdOverride == null ? userId : userIdOverride, end);
	}

	static String body(HttpExchange ex) throws IOException {
		return URLDecoder.decode(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8),
				StandardCharsets.UTF_8);
	}

	static void reply(HttpExchange ex, int status, String json) throws IOException {
		byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().set("Content-Type", "application/json");
		ex.sendResponseHeaders(status, bytes.length);
		try (OutputStream os = ex.getResponseBody()) {
			os.write(bytes);
		}
	}

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void checkoutWebhooksAndPremiumBenefits() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		userId = jdbc.sql("SELECT id FROM users WHERE username = :u").param("u", ana.username()).query(UUID.class).single()
			.toString();

		// Planes públicos: gratuito y Premium con su precio
		assertThat(send(null, "GET", "/api/v1/plans", null)).bodyJson().satisfies(json -> {
			// Gratis, Premium y Tienda Pro (ADR-077)
			assertThat(json).extractingPath("$[*].code").asArray().containsExactly("FREE", "PREMIUM", "SHOP_PRO");
			assertThat(json).extractingPath("$[1].priceMonthlyCents").isEqualTo(499);
			assertThat(json).extractingPath("$[1].priceYearlyCents").isEqualTo(4999);
			assertThat(json).extractingPath("$[1].features[?(@.key == 'stats.advanced')].enabled").asArray()
				.containsExactly(true);
		});

		// Sin suscripción: gratuito, con prueba disponible y sin portal
		assertThat(send(ana, "GET", "/api/v1/me/subscription", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.plan").isEqualTo("FREE");
			assertThat(json).extractingPath("$.billingEnabled").isEqualTo(true);
			assertThat(json).extractingPath("$.trialAvailable").isEqualTo(true);
			assertThat(json).extractingPath("$.trialDays").isEqualTo(14);
			assertThat(json).extractingPath("$.canManage").isEqualTo(false);
		});
		assertThat(send(ana, "POST", "/api/v1/me/subscription/portal", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, "GET", "/api/v1/users/" + ana.username() + "/stats", null)).bodyJson()
			.extractingPath("$.advancedLocked")
			.isEqualTo(true);

		// Checkout: precio, prueba de 14 días, email, usuario e IVA automático
		assertThat(send(ana, "POST", "/api/v1/me/subscription/checkout", "{\"interval\":\"week\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "POST", "/api/v1/me/subscription/checkout", "{\"interval\":\"month\"}")).bodyJson()
			.extractingPath("$.url")
			.isEqualTo("https://checkout.stripe.test/c/cs_test_1");
		assertThat(forms.get("checkout")).contains("mode=subscription", "line_items[0][price]=price_month",
				"subscription_data[trial_period_days]=14", "customer_email=" + ana.email(), "client_reference_id=" + userId,
				"automatic_tax[enabled]=true");

		// Webhooks: la firma es obligatoria y válida en el tiempo
		String completed = event("evt_1", "checkout.session.completed", """
				{"id":"cs_test_1","object":"checkout.session","client_reference_id":"%s","customer":"cus_1","subscription":"sub_1"}
				""".formatted(userId));
		assertThat(webhook(completed, "t=" + now() + ",v1=deadbeef")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(webhook(completed, sign(completed, now() - 3600))).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(webhook(completed, sign(completed, now()))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(webhook(completed, sign(completed, now()))).hasStatus(HttpStatus.NO_CONTENT); // repetido: se ignora

		// Premium en prueba: ventajas activas
		assertThat(send(ana, "GET", "/api/v1/me/subscription", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.plan").isEqualTo("PREMIUM");
			assertThat(json).extractingPath("$.status").isEqualTo("trialing");
			assertThat(json).extractingPath("$.interval").isEqualTo("month");
			assertThat(json).extractingPath("$.trialAvailable").isEqualTo(false);
			assertThat(json).extractingPath("$.canManage").isEqualTo(true);
		});
		assertThat(send(ana, "GET", "/api/v1/me/entitlements", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.plan").isEqualTo("PREMIUM");
			assertThat(json).extractingPath("$.features['collection.max_items'].limit").isNull();
			assertThat(json).extractingPath("$.features['dashboard.premium_themes'].enabled").isEqualTo(true);
		});
		assertThat(send(bob, "GET", "/api/v1/users/" + ana.username(), null)).bodyJson()
			.extractingPath("$.supporter")
			.isEqualTo(true);
		assertThat(send(ana, "GET", "/api/v1/users/" + ana.username() + "/stats", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.advancedLocked").isEqualTo(false);
			assertThat(json).extractingPath("$.advanced.spentPerMonth.length()").isEqualTo(12);
		});
		// A otros no se les muestran las estadísticas avanzadas
		assertThat(send(bob, "GET", "/api/v1/users/" + ana.username() + "/stats", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.advanced").isNull();
			assertThat(json).extractingPath("$.advancedLocked").isEqualTo(false);
		});
		assertThat(send(ana, "POST", "/api/v1/me/subscription/checkout", "{\"interval\":\"year\"}"))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(send(ana, "POST", "/api/v1/me/subscription/portal", null)).bodyJson()
			.extractingPath("$.url")
			.isEqualTo("https://billing.stripe.test/p/bps_1");
		assertThat(forms.get("portal")).contains("customer=cus_1", "return_url=http://localhost:4200/settings/subscription");

		// Cancelación al final del periodo: sigue en Premium hasta entonces
		String updated = event("evt_2", "customer.subscription.updated", subscription("active", true, null));
		assertThat(webhook(updated, sign(updated, now()))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "GET", "/api/v1/me/subscription", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.plan").isEqualTo("PREMIUM");
			assertThat(json).extractingPath("$.cancelAtPeriodEnd").isEqualTo(true);
		});

		// Aviso de fin de prueba y cobro fallido (se mantiene Premium mientras Stripe reintenta)
		String trialEnding = event("evt_2a", "customer.subscription.trial_will_end", subscription("trialing", false, null));
		assertThat(webhook(trialEnding, sign(trialEnding, now()))).hasStatus(HttpStatus.NO_CONTENT);
		String pastDue = event("evt_2b", "customer.subscription.updated", subscription("past_due", false, null));
		assertThat(webhook(pastDue, sign(pastDue, now()))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "GET", "/api/v1/me/subscription", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.plan").isEqualTo("PREMIUM");
			assertThat(json).extractingPath("$.status").isEqualTo("past_due");
		});

		// Fin de la suscripción: vuelve al gratuito, sin insignia; la prueba ya no se repite
		String deleted = event("evt_3", "customer.subscription.deleted", subscription("canceled", false, null));
		assertThat(webhook(deleted, sign(deleted, now()))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "GET", "/api/v1/me/subscription", null)).bodyJson().extractingPath("$.plan").isEqualTo("FREE");
		assertThat(send(bob, "GET", "/api/v1/users/" + ana.username(), null)).bodyJson()
			.extractingPath("$.supporter")
			.isEqualTo(false);
		assertThat(send(ana, "POST", "/api/v1/me/subscription/checkout", "{\"interval\":\"year\"}")).hasStatusOk();
		assertThat(forms.get("checkout")).contains("customer=cus_1", "line_items[0][price]=price_year")
			.doesNotContain("trial_period_days", "customer_email");
		assertThat(jdbc.sql("""
				SELECT p.code || ':' || s.status FROM user_subscriptions s JOIN plans p ON p.id = s.plan_id
				WHERE s.user_id = :u ORDER BY s.created_at, s.id
				""").param("u", UUID.fromString(userId)).query(String.class).list())
			.containsExactly("FREE:CANCELLED", "PREMIUM:EXPIRED", "FREE:ACTIVE");

		// Avisos propios de Premium, con enlace a la suscripción
		String inbox = await(ana, "/api/v1/me/notifications", b -> JsonPath.<List<String>>read(b, "$.content[*].type")
			.containsAll(List.of("PREMIUM_STARTED", "PREMIUM_TRIAL_ENDING", "PREMIUM_PAYMENT_FAILED", "PREMIUM_ENDED")));
		assertThat(JsonPath.<List<String>>read(inbox, "$.content[?(@.type == 'PREMIUM_STARTED')].payload.date")).hasSize(1);
		assertThat(JsonPath.<List<String>>read(inbox, "$.content[*].type").stream().filter("PREMIUM_STARTED"::equals))
			.hasSize(1);

		// Administración: suscripciones y límites de los planes
		LoggedIn admin = new AuthTestSupport(mvc, mail).admin(jdbc);
		assertThat(send(ana, "GET", "/api/v1/admin/subscriptions", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "GET", "/api/v1/admin/subscriptions?status=canceled", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.content[?(@.id == 'sub_1')].username").asArray()
				.containsExactly(ana.username());
			assertThat(json).extractingPath("$.counts[?(@.status == 'canceled')].count").asArray().containsExactly(1);
		});
		assertThat(send(admin, "GET", "/api/v1/admin/features", null)).bodyJson()
			.extractingPath("$[*].key")
			.asArray()
			.contains("stats.advanced", "collection.max_items");
		assertThat(send(ana, "PUT", "/api/v1/admin/plans/FREE/features/dashboard.max_dashboards",
				"{\"enabled\":true,\"limit\":4}")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "PUT", "/api/v1/admin/plans/FREE/features/stats.advanced", "{\"enabled\":true,\"limit\":3}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, "PUT", "/api/v1/admin/plans/NOPE/features/stats.advanced", "{\"enabled\":true}"))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(admin, "PUT", "/api/v1/admin/plans/FREE/features/dashboard.max_dashboards",
				"{\"enabled\":true,\"limit\":4}")).hasStatusOk();
		try {
			assertThat(send(bob, "GET", "/api/v1/me/entitlements", null)).bodyJson()
				.extractingPath("$.features['dashboard.max_dashboards'].limit")
				.isEqualTo(4);
		}
		finally {
			// Otros tests comparten la base de datos: se deja el límite como estaba
			assertThat(send(admin, "PUT", "/api/v1/admin/plans/FREE/features/dashboard.max_dashboards",
					"{\"enabled\":true,\"limit\":3}")).hasStatusOk();
		}
	}

	private String await(LoggedIn who, String uri, java.util.function.Predicate<String> condition)
			throws InterruptedException {
		Instant deadline = Instant.now().plusSeconds(10);
		while (true) {
			String b = com.hobbycenter.AuthTestSupport.contentOf(send(who, "GET", uri, null).getResponse());
			if (condition.test(b)) {
				return b;
			}
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met for " + uri + ": " + b);
			}
			Thread.sleep(150);
		}
	}

	static long now() {
		return Instant.now().getEpochSecond();
	}

	static String event(String id, String type, String object) {
		return "{\"id\":\"" + id + "\",\"object\":\"event\",\"type\":\"" + type + "\",\"data\":{\"object\":" + object.strip()
				+ "}}";
	}

	static String sign(String payload, long timestamp) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		String sig = HexFormat.of().formatHex(mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8)));
		return "t=" + timestamp + ",v1=" + sig;
	}

	private MvcTestResult webhook(String payload, String signature) {
		return mvc.post()
			.uri("/api/v1/webhooks/billing")
			.header("Stripe-Signature", signature)
			.contentType(MediaType.APPLICATION_JSON)
			.content(payload)
			.exchange();
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			default -> mvc.get().uri(uri);
		};
		if (who != null) {
			request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		}
		request.header(HttpHeaders.ACCEPT_LANGUAGE, "es");
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
