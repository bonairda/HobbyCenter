package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/**
 * Compra directa en tiendas (ADR-107): el pedido aparta las existencias al momento, se paga a la
 * tienda con las formas que ella acepta, se recoge o se envía y el comprador confirma que le llegó.
 */
@IntegrationTest
class ShopOrdersTests {

	private static final String GAME_TYPE = "01900000-0000-7000-8000-000000000702";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void buyShipAndReceive() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn buyer = auth.registerVerifyAndLogin();
		String[] shop = shopWithProduct(owner, 3);
		String shopId = shop[0];
		String orders = "/api/v1/shops/" + shopId + "/products/" + shop[1] + "/orders";

		// Por defecto: solo pago en la tienda y sin envíos
		assertThat(mvc.get().uri("/api/v1/shops/" + shopId + "/sales").exchange()).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.paymentMethods").asArray().containsExactly("IN_STORE");
			assertThat(json).extractingPath("$.ships").isEqualTo(false);
		});
		assertThat(send(buyer, HttpMethod.POST, orders,
				"{\"quantity\":1,\"fulfilment\":\"SHIPPING\",\"paymentMethod\":\"CASH_ON_DELIVERY\",\"shipName\":\"Bea\",\"shipAddress\":\"Calle 1\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(buyer, HttpMethod.POST, orders,
				"{\"quantity\":1,\"fulfilment\":\"PICKUP\",\"paymentMethod\":\"BIZUM\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

		// La tienda acepta Bizum y contra reembolso, y envía por 4,50 €
		String sales = "{\"paymentMethods\":[\"IN_STORE\",\"BIZUM\",\"CASH_ON_DELIVERY\"],\"ships\":true,"
				+ "\"shippingCents\":450,\"paymentInstructions\":\"Bizum al 600 000 000\"}";
		assertThat(send(buyer, HttpMethod.PUT, "/api/v1/shops/" + shopId + "/sales", sales)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(owner, HttpMethod.PUT, "/api/v1/shops/" + shopId + "/sales", sales)).hasStatusOk();

		assertThat(send(buyer, HttpMethod.POST, orders,
				"{\"quantity\":2,\"fulfilment\":\"SHIPPING\",\"paymentMethod\":\"CASH_ON_DELIVERY\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		MvcTestResult created = send(buyer, HttpMethod.POST, orders,
				"{\"quantity\":2,\"fulfilment\":\"SHIPPING\",\"paymentMethod\":\"CASH_ON_DELIVERY\",\"shipName\":\"Bea\",\"shipAddress\":\"Calle Mayor 1, Madrid\",\"shipPhone\":\"600111222\"}");
		assertThat(created).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.kind").isEqualTo("ORDER");
			assertThat(json).extractingPath("$.status").isEqualTo("CONFIRMED");
			assertThat(json).extractingPath("$.totalCents").isEqualTo(5450);
			assertThat(json).extractingPath("$.paymentInstructions").isEqualTo("Bizum al 600 000 000");
		});
		String id = JsonPath.read(AuthTestSupport.contentOf(created.getResponse()), "$.id");
		assertThat(stock(shop[1])).isEqualTo(1);

		assertThat(send(owner, HttpMethod.GET, "/api/v1/reservations/" + id, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.shipAddress").isEqualTo("Calle Mayor 1, Madrid");
			assertThat(json).extractingPath("$.canMarkPaid").isEqualTo(true);
			assertThat(json).extractingPath("$.canShip").isEqualTo(true);
		});
		assertThat(send(buyer, HttpMethod.POST, "/api/v1/reservations/" + id + "/received", null))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(send(owner, HttpMethod.POST, "/api/v1/reservations/" + id + "/ship", "{\"tracking\":\"ES123\"}"))
			.bodyJson()
			.extractingPath("$.tracking")
			.isEqualTo("ES123");
		assertThat(send(buyer, HttpMethod.POST, "/api/v1/reservations/" + id + "/cancel", null))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(send(buyer, HttpMethod.POST, "/api/v1/reservations/" + id + "/received", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.status").isEqualTo("COMPLETED");
				assertThat(json).extractingPath("$.soldAmountCents").isEqualTo(5450);
			});

		// Recoger en la tienda y pagar allí: la tienda marca el pago y la venta
		String pickup = JsonPath.read(AuthTestSupport.contentOf(send(buyer, HttpMethod.POST, orders,
				"{\"quantity\":1,\"fulfilment\":\"PICKUP\",\"paymentMethod\":\"IN_STORE\"}").getResponse()), "$.id");
		assertThat(send(owner, HttpMethod.POST, "/api/v1/reservations/" + pickup + "/paid", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.paidAt").isNotNull();
				assertThat(json).extractingPath("$.expiresAt").isNull();
				assertThat(json).extractingPath("$.canShip").isEqualTo(false);
			});
		assertThat(send(owner, HttpMethod.POST, "/api/v1/reservations/" + pickup + "/complete", null)).bodyJson()
			.extractingPath("$.soldAmountCents")
			.isEqualTo(2500);
		assertThat(stock(shop[1])).isZero();
	}

	private String[] shopWithProduct(LoggedIn owner, int stock) {
		String shopId = JsonPath.read(AuthTestSupport.contentOf(
				send(owner, HttpMethod.POST, "/api/v1/shops", "{\"name\":\"Pedidos " + System.nanoTime() + "\"}")
					.getResponse()),
				"$.id");
		UUID item = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST(:type AS uuid)
				""").param("id", item).param("title", "Comprable " + item).param("slug", "o-" + item)
			.param("type", GAME_TYPE).update();
		String productId = JsonPath.read(AuthTestSupport.contentOf(send(owner, HttpMethod.POST,
				"/api/v1/shops/" + shopId + "/products",
				"{\"itemId\":\"" + item + "\",\"priceCents\":2500,\"stock\":" + stock + "}").getResponse()), "$.id");
		return new String[] { shopId, productId };
	}

	private int stock(String productId) {
		return jdbc.sql("SELECT stock FROM shop_products WHERE id = CAST(:id AS uuid)")
			.param("id", productId)
			.query(Integer.class)
			.single();
	}

	private MvcTestResult send(LoggedIn who, HttpMethod method, String uri, String json) {
		var request = mvc.method(method).uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
