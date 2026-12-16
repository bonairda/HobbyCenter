package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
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

/** Reservas en tiendas, su conversación, la caducidad y las tiendas en el mercado (ADR-078). */
@IntegrationTest
class ShopReservationsTests {

	private static final String GAME_TYPE = "01900000-0000-7000-8000-000000000702";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	org.springframework.context.ApplicationContext context;

	@Test
	void reserveConfirmSellAndChat() throws InterruptedException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn buyer = auth.registerVerifyAndLogin();
		Shop shop = shopWithProduct(owner, 2);

		// La propia tienda no reserva; sin existencias suficientes, tampoco
		assertThat(reserve(owner, shop, 1)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(reserve(buyer, shop, 3)).hasStatus(HttpStatus.CONFLICT);

		MvcTestResult created = reserve(buyer, shop, 2);
		assertThat(created).hasStatus(HttpStatus.CREATED);
		String body = AuthTestSupport.contentOf(created.getResponse());
		String id = JsonPath.read(body, "$.id");
		assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("PENDING");
		assertThat((Boolean) JsonPath.read(body, "$.canConfirm")).isFalse();

		// La tienda la ve y la confirma: aparta las existencias
		assertThat(send(owner, HttpMethod.GET, "/api/v1/shops/" + shop.id + "/reservations?open=true", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$[0].id").isEqualTo(id);
				assertThat(json).extractingPath("$[0].canConfirm").isEqualTo(true);
				assertThat(json).extractingPath("$[0].customer.username").isEqualTo(buyer.username());
			});
		assertThat(send(buyer, HttpMethod.POST, "/api/v1/reservations/" + id + "/confirm", null))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(owner, HttpMethod.POST, "/api/v1/reservations/" + id + "/confirm", null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("CONFIRMED");
		assertThat(stock(shop)).isZero();
		assertThat(mvc.get().uri("/api/v1/items/" + shop.itemId + "/shop-offers").exchange()).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();

		// Conversación: el comprador escribe y la tienda responde
		assertThat(send(buyer, HttpMethod.POST, "/api/v1/reservations/" + id + "/messages", "{\"body\":\"¿Paso el lunes?\"}"))
			.hasStatus(HttpStatus.CREATED);
		send(owner, HttpMethod.POST, "/api/v1/reservations/" + id + "/messages", "{\"body\":\"Perfecto\"}");
		assertThat(send(buyer, HttpMethod.GET, "/api/v1/reservations/" + id + "/messages", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$[*].body").asArray().containsExactly("¿Paso el lunes?", "Perfecto");
				assertThat(json).extractingPath("$[1].asShop").isEqualTo(true);
			});

		// Vendida: queda el importe de la venta
		assertThat(send(owner, HttpMethod.POST, "/api/v1/reservations/" + id + "/complete", "{\"amountCents\":5500}"))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.status").isEqualTo("COMPLETED");
				assertThat(json).extractingPath("$.soldAmountCents").isEqualTo(5500);
			});
		assertThat(send(buyer, HttpMethod.POST, "/api/v1/reservations/" + id + "/cancel", null))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(send(buyer, HttpMethod.GET, "/api/v1/me/reservations", null)).bodyJson()
			.extractingPath("$[0].status")
			.isEqualTo("COMPLETED");

		// Avisos para el comprador (asíncronos)
		waitFor("SELECT count(*) FROM notifications n JOIN users u ON u.id = n.recipient_id WHERE u.username = '"
				+ buyer.username() + "' AND n.type IN ('SHOP_RESERVATION', 'SHOP_MESSAGE')");
	}

	/** Dos cambios a la vez sobre la misma reserva se aplican uno tras otro (bloqueo de la fila). */
	@Test
	void concurrentCancelsReturnTheStockOnce() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn buyer = auth.registerVerifyAndLogin();
		Shop shop = shopWithProduct(owner, 3);
		String id = JsonPath.read(AuthTestSupport.contentOf(reserve(buyer, shop, 2).getResponse()), "$.id");
		send(owner, HttpMethod.POST, "/api/v1/reservations/" + id + "/confirm", null);
		assertThat(stock(shop)).isEqualTo(1);

		java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
		try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
			java.util.List<java.util.concurrent.Future<Integer>> results = new java.util.ArrayList<>();
			for (int i = 0; i < 4; i++) {
				LoggedIn who = i % 2 == 0 ? buyer : owner;
				results.add(pool.submit(() -> {
					start.await();
					return send(who, HttpMethod.POST, "/api/v1/reservations/" + id + "/cancel", null).getResponse()
						.getStatus();
				}));
			}
			start.countDown();
			long ok = 0;
			for (var r : results) {
				ok += r.get() == 200 ? 1 : 0;
			}
			assertThat(ok).isEqualTo(1);
		}
		assertThat(stock(shop)).isEqualTo(3);
	}

	@Test
	void cancellingAConfirmedReservationReturnsTheStockAndOldOnesExpire() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn buyer = auth.registerVerifyAndLogin();
		Shop shop = shopWithProduct(owner, 3);

		String first = JsonPath.read(AuthTestSupport.contentOf(reserve(buyer, shop, 2).getResponse()), "$.id");
		send(owner, HttpMethod.POST, "/api/v1/reservations/" + first + "/confirm", null);
		assertThat(stock(shop)).isEqualTo(1);
		assertThat(send(buyer, HttpMethod.POST, "/api/v1/reservations/" + first + "/cancel", null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("CANCELLED");
		assertThat(stock(shop)).isEqualTo(3);

		// Una pendiente sin respuesta caduca
		String second = JsonPath.read(AuthTestSupport.contentOf(reserve(buyer, shop, 1).getResponse()), "$.id");
		jdbc.sql("UPDATE shop_reservations SET expires_at = now() - interval '1 minute' WHERE id = CAST(:id AS uuid)")
			.param("id", second)
			.update();
		assertThat(expireNow()).isGreaterThanOrEqualTo(1);
		assertThat(send(buyer, HttpMethod.GET, "/api/v1/reservations/" + second, null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("EXPIRED");
	}

	@Test
	void shopProductsShowInTheMarketplace() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		Shop shop = shopWithProduct(owner, 1);
		assertThat(mvc.get().uri("/api/v1/shop-offers?hobby=gaming&q=" + shop.title.substring(0, 12)).exchange())
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.content[0].productId").isEqualTo(shop.productId);
				assertThat(json).extractingPath("$.content[0].item.title").isEqualTo(shop.title);
			});
		assertThat(mvc.get().uri("/api/v1/shop-offers?hobby=no-existe").exchange()).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);
	}

	/** La tarea de caducidad (clase interna del módulo). */
	private int expireNow() {
		try {
			Object bean = context.getBean(Class.forName("com.hobbycenter.shops.internal.ReservationService"));
			var method = bean.getClass().getDeclaredMethod("expire");
			method.setAccessible(true);
			return (int) method.invoke(bean);
		}
		catch (ReflectiveOperationException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private record Shop(String id, String productId, String itemId, String title) {
	}

	private Shop shopWithProduct(LoggedIn owner, int stock) {
		String shopId = JsonPath.read(AuthTestSupport.contentOf(
				send(owner, HttpMethod.POST, "/api/v1/shops", "{\"name\":\"Reservas " + System.nanoTime() + "\"}")
					.getResponse()),
				"$.id");
		UUID item = UUID.randomUUID();
		String title = "Reservable " + item;
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST(:type AS uuid)
				""").param("id", item).param("title", title).param("slug", "r-" + item).param("type", GAME_TYPE).update();
		String productId = JsonPath.read(AuthTestSupport.contentOf(send(owner, HttpMethod.POST,
				"/api/v1/shops/" + shopId + "/products",
				"{\"itemId\":\"" + item + "\",\"priceCents\":2500,\"stock\":" + stock + "}").getResponse()), "$.id");
		return new Shop(shopId, productId, item.toString(), title);
	}

	private MvcTestResult reserve(LoggedIn who, Shop shop, int quantity) {
		return send(who, HttpMethod.POST, "/api/v1/shops/" + shop.id + "/products/" + shop.productId + "/reservations",
				"{\"quantity\":" + quantity + ",\"message\":\"Lo recojo esta semana\"}");
	}

	private int stock(Shop shop) {
		return jdbc.sql("SELECT stock FROM shop_products WHERE id = CAST(:id AS uuid)")
			.param("id", shop.productId)
			.query(Integer.class)
			.single();
	}

	private void waitFor(String countSql) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (Instant.now().isBefore(deadline)) {
			if (jdbc.sql(countSql).query(Long.class).single() > 0) {
				return;
			}
			Thread.sleep(100);
		}
		throw new AssertionError("Sin avisos");
	}

	private MvcTestResult send(LoggedIn who, HttpMethod method, String uri, String json) {
		var request = mvc.method(method).uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
