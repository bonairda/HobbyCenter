package com.hobbycenter.marketplace.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/**
 * Pago protegido ACTIVADO solo en esta prueba, con una pasarela falsa (ADR-106): se cobra, queda
 * retenido, el envío pone el plazo y la confirmación del comprador lo entrega menos la comisión;
 * cancelar con el dinero retenido lo devuelve; al acabar el plazo se entrega solo.
 */
@IntegrationTest
@TestPropertySource(properties = "hobbycenter.marketplace.protected-payments.enabled=true")
@Import(ProtectedPaymentsFlowTests.FakeGatewayConfig.class)
class ProtectedPaymentsFlowTests {

	/** Pasarela de pruebas: apunta lo que se le pide. */
	static class FakeGateway implements PaymentGateway {

		final List<String> calls = new CopyOnWriteArrayList<>();

		@Override
		public String provider() {
			return "FAKE";
		}

		@Override
		public boolean available() {
			return true;
		}

		@Override
		public Charge charge(UUID paymentId, long amountCents, long feeCents, String currency, String returnUrl) {
			calls.add("charge " + amountCents + " " + feeCents);
			return new Charge("pi_" + paymentId, "https://pay.example/" + paymentId);
		}

		@Override
		public String release(String providerPaymentId, String sellerAccountId, long amountCents, String currency) {
			calls.add("release " + sellerAccountId + " " + amountCents);
			return "tr_" + providerPaymentId;
		}

		@Override
		public void refund(String providerPaymentId) {
			calls.add("refund " + providerPaymentId);
		}

	}

	@TestConfiguration
	static class FakeGatewayConfig {

		@Bean
		@Primary
		FakeGateway fakePaymentGateway() {
			return new FakeGateway();
		}

	}

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ProtectedPaymentService payments;

	@Autowired
	FakeGateway gateway;

	@Test
	void holdsAndReleasesTheMoney() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		assertThat(send(null, "GET", "/api/v1/marketplace/protected-payments", null)).bodyJson()
			.extractingPath("$.enabled")
			.isEqualTo(true);

		String tx = agreed(ana, bob, 2500);
		// El vendedor aún no puede cobrar
		assertThat(send(bob, "POST", "/api/v1/marketplace/transactions/" + tx + "/protected-payment", null)).hasStatus(422);
		payoutAccount(ana, "acct_ana");
		assertThat(send(ana, "POST", "/api/v1/marketplace/transactions/" + tx + "/protected-payment", null)).hasStatus(404);
		String started = body(send(bob, "POST", "/api/v1/marketplace/transactions/" + tx + "/protected-payment", null));
		assertThat(JsonPath.<String>read(started, "$.status")).isEqualTo("REQUIRES_PAYMENT");
		assertThat(JsonPath.<Integer>read(started, "$.feeCents")).isEqualTo(125);
		assertThat(JsonPath.<String>read(started, "$.checkoutUrl")).startsWith("https://pay.example/");

		payments.markPaid("pi_" + JsonPath.read(started, "$.id"));
		send(ana, "POST", "/api/v1/marketplace/transactions/" + tx + "/ship", null);
		assertThat(send(bob, "GET", "/api/v1/marketplace/transactions/" + tx + "/protected-payment", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.status").isEqualTo("HELD");
				assertThat(json).extractingPath("$.holdUntil").isNotNull();
			});
		send(bob, "POST", "/api/v1/marketplace/transactions/" + tx + "/complete", null);
		assertThat(send(ana, "GET", "/api/v1/marketplace/transactions/" + tx + "/protected-payment", null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("RELEASED");
		assertThat(gateway.calls).contains("release acct_ana 2375");

		// Cancelar con el dinero retenido lo devuelve
		String tx2 = agreed(ana, bob, 1000);
		String p2 = JsonPath.read(body(send(bob, "POST", "/api/v1/marketplace/transactions/" + tx2 + "/protected-payment",
				null)), "$.id");
		payments.markPaid("pi_" + p2);
		send(bob, "POST", "/api/v1/marketplace/transactions/" + tx2 + "/cancel", null);
		assertThat(send(bob, "GET", "/api/v1/marketplace/transactions/" + tx2 + "/protected-payment", null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("REFUNDED");

		// Plazo acabado sin confirmar ni disputar: se entrega solo
		String tx3 = agreed(ana, bob, 4000);
		String p3 = JsonPath.read(body(send(bob, "POST", "/api/v1/marketplace/transactions/" + tx3 + "/protected-payment",
				null)), "$.id");
		payments.markPaid("pi_" + p3);
		send(ana, "POST", "/api/v1/marketplace/transactions/" + tx3 + "/ship", null);
		jdbc.sql("UPDATE marketplace_payments SET hold_until = now() - interval '1 minute' WHERE id = CAST(:id AS uuid)")
			.param("id", p3)
			.update();
		assertThat(payments.releaseExpired()).isGreaterThanOrEqualTo(1);
		assertThat(send(bob, "GET", "/api/v1/marketplace/transactions/" + tx3 + "/protected-payment", null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("RELEASED");
	}

	/** Ana vende (desde su colección) y Bob compra por {@code cents}: transacción acordada. */
	private String agreed(LoggedIn seller, LoggedIn buyer, long cents) {
		UUID item = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", item).param("title", "Pago " + item).param("slug", "pay-" + item).update();
		send(seller, "PUT", "/api/v1/me/items/" + item, "{\"inCollection\":true}");
		String listing = JsonPath.read(body(send(seller, "POST", "/api/v1/marketplace/listings",
				"{\"itemId\":\"%s\",\"type\":\"SALE\",\"priceCents\":%d}".formatted(item, cents))), "$.id");
		String offer = JsonPath.read(body(send(buyer, "POST", "/api/v1/marketplace/listings/" + listing + "/offers",
				"{\"amountCents\":%d}".formatted(cents))), "$.id");
		return JsonPath.read(body(send(seller, "POST", "/api/v1/marketplace/offers/" + offer + "/accept", null)),
				"$.transactionId");
	}

	private void payoutAccount(LoggedIn who, String account) {
		jdbc.sql("""
				INSERT INTO seller_payout_accounts (user_id, provider, provider_account_id, status)
				SELECT id, 'FAKE', :acct, 'ACTIVE' FROM users WHERE username = :u
				""").param("acct", account).param("u", who.username()).update();
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			default -> mvc.get().uri(uri);
		};
		if (who != null) {
			request = request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		}
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
