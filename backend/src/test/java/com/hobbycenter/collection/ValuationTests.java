package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/**
 * Valor de la colección (ADR-100): con solo precios pedidos se usa su mediana; en cuanto hay
 * ventas cerradas, la de las ventas. El valor total multiplica por las unidades y se guarda la foto
 * del día.
 */
@IntegrationTest
class ValuationTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void askingPricesThenSalesDriveTheEstimate() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn shopOwner = auth.registerVerifyAndLogin();
		UUID item = item("Juego valorado " + UUID.randomUUID());

		String shop = JsonPath.read(body(send(shopOwner, "POST", "/api/v1/shops", "{\"name\":\"Tienda precios\"}")), "$.id");
		String product = JsonPath.read(body(send(shopOwner, "POST", "/api/v1/shops/" + shop + "/products",
				"{\"itemId\":\"%s\",\"priceCents\":2000,\"stock\":3}".formatted(item))), "$.id");
		String shop2 = JsonPath.read(body(send(ana, "POST", "/api/v1/shops", "{\"name\":\"Otra tienda precios\"}")), "$.id");
		send(ana, "POST", "/api/v1/shops/" + shop2 + "/products", "{\"itemId\":\"%s\",\"priceCents\":3000,\"stock\":1}".formatted(item));

		assertThat(send(null, "GET", "/api/v1/items/" + item + "/price-history", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.estimate.valueCents").isEqualTo(2500);
			assertThat(json).extractingPath("$.estimate.basis").isEqualTo("ASKING");
		});

		// Una venta cerrada en la tienda: manda sobre los precios pedidos
		jdbc.sql("""
				INSERT INTO shop_reservations (id, shop_id, product_id, item_id, item_title, user_id, quantity, price_cents,
				                               currency, status, created_at, completed_at, sold_amount_cents)
				VALUES (:id, CAST(:shop AS uuid), CAST(:product AS uuid), :item, 'x', :user, 2, 2000, 'EUR', 'COMPLETED',
				        now(), now(), 3600)
				""")
			.param("id", UUID.randomUUID())
			.param("shop", shop)
			.param("product", product)
			.param("item", item)
			.param("user", UUID.randomUUID())
			.update();
		assertThat(send(null, "GET", "/api/v1/items/" + item + "/price-history", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.estimate.valueCents").isEqualTo(1800);
			assertThat(json).extractingPath("$.estimate.basis").isEqualTo("SALES");
			assertThat(json).extractingPath("$.weeks.length()").isEqualTo(1);
		});

		// Mi colección: dos unidades
		send(ana, "PUT", "/api/v1/me/items/" + item, "{\"inCollection\":true,\"quantity\":2,\"purchasePriceCents\":1500}");
		assertThat(send(ana, "GET", "/api/v1/me/items/value", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.valueCents").isEqualTo(3600);
			assertThat(json).extractingPath("$.currency").isEqualTo("EUR");
			assertThat(json).extractingPath("$.valuedItems").isEqualTo(1);
			assertThat(json).extractingPath("$.purchaseCents").isEqualTo(3000);
			assertThat(json).extractingPath("$.history.length()").isEqualTo(1);
		});
	}

	/** ADR-179: una carta vale lo que dice Cardmarket, hasta que haya ventas de aquí. */
	@Test
	void aCardIsWorthItsCardmarketPriceUntilItSells() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		UUID card = item("Carta valorada " + UUID.randomUUID());
		jdbc.sql("""
				UPDATE items SET content_type_id = t.id, hobby_id = t.hobby_id,
				                 attributes = '{"marketPrice": {"amount": 1235, "currency": "EUR"}}'::jsonb
				FROM content_types t
				WHERE items.id = :id AND t.id = CAST('01900000-0000-7000-8000-000000000902' AS uuid)
				""").param("id", card).update();
		String shop = JsonPath.read(body(send(ana, "POST", "/api/v1/shops", "{\"name\":\"Tienda de cartas\"}")), "$.id");
		send(ana, "POST", "/api/v1/shops/" + shop + "/products", "{\"itemId\":\"%s\",\"priceCents\":9900,\"stock\":1}".formatted(card));

		assertThat(send(null, "GET", "/api/v1/items/" + card + "/price-history", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.estimate.valueCents").isEqualTo(1235);
			assertThat(json).extractingPath("$.estimate.basis").isEqualTo("MARKET");
		});
		send(ana, "PUT", "/api/v1/me/items/" + card, "{\"inCollection\":true,\"quantity\":3}");
		assertThat(send(ana, "GET", "/api/v1/me/items/value", null)).bodyJson()
			.extractingPath("$.valueCents").isEqualTo(3705);

		// Repetidas, o con más o menos copias (ADR-183)
		send(ana, "PUT", "/api/v1/me/items/" + item("Suelta " + UUID.randomUUID()), "{\"inCollection\":true,\"quantity\":1}");
		for (var expected : java.util.Map.of("minQuantity=2", 1, "minQuantity=4", 0, "maxQuantity=1", 1, "maxQuantity=3", 2,
				"minQuantity=3&maxQuantity=3", 1)
			.entrySet()) {
			assertThat(send(ana, "GET", "/api/v1/me/items?inCollection=true&sort=quantity&" + expected.getKey(), null)).bodyJson()
				.extractingPath("$.totalElements")
				.isEqualTo(expected.getValue());
		}
	}

	/** ADR-194: lo gastado por periodos, comparado con antes, y solo con la función de estadísticas. */
	@Test
	void spendingIsComparedWithThePreviousPeriod() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		assertThat(send(ana, "GET", "/api/v1/me/money", null)).hasStatus(403);
		jdbc.sql("UPDATE user_subscriptions SET plan_id = (SELECT id FROM plans WHERE code = 'PREMIUM') WHERE user_id = (SELECT id FROM users WHERE username = :u)")
			.param("u", ana.username())
			.update();
		java.time.LocalDate thisYear = java.time.LocalDate.now(java.time.ZoneOffset.UTC).withDayOfYear(1);
		buy(ana, 1000, 2, thisYear);
		buy(ana, 500, 1, thisYear.minusYears(1));
		send(ana, "PUT", "/api/v1/me/items/" + item("Sin precio " + UUID.randomUUID()), "{\"inCollection\":true}");

		assertThat(send(ana, "GET", "/api/v1/me/money?period=YEAR", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.spentCents").isEqualTo(2000);
			assertThat(json).extractingPath("$.previousCents").isEqualTo(500);
			assertThat(json).extractingPath("$.totalPaidCents").isEqualTo(2500);
			assertThat(json).extractingPath("$.unpriced").isEqualTo(1);
			assertThat(json).extractingPath("$.owned").asArray().containsExactly("gaming");
			assertThat(json).extractingPath("$.purchases.length()").isEqualTo(1);
		});
		// Un periodo ya pasado se compara entero, y otro hobby no cuenta lo de este
		assertThat(send(ana, "GET", "/api/v1/me/money?period=YEAR&at=" + thisYear.minusDays(1), null)).bodyJson()
			.extractingPath("$.spentCents").isEqualTo(500);
		assertThat(send(ana, "GET", "/api/v1/me/money?period=YEAR&hobby=books", null)).bodyJson()
			.extractingPath("$.spentCents").isEqualTo(0);
	}

	private void buy(LoggedIn who, int cents, int quantity, java.time.LocalDate day) {
		assertThat(send(who, "PUT", "/api/v1/me/items/" + item("Comprado " + UUID.randomUUID()),
				"{\"inCollection\":true,\"quantity\":%d,\"purchasePriceCents\":%d,\"currency\":\"EUR\",\"acquiredAt\":\"%s\"}"
					.formatted(quantity, cents, day))).hasStatusOk();
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "val-" + id).update();
		return id;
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
