package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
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

/** Importación CSV, eventos, reseñas, estadísticas y «cerca de mí» (ADR-080). */
@IntegrationTest
class ShopExtrasTests {

	private static final String GAME_TYPE = "01900000-0000-7000-8000-000000000702";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void csvImportNeedsShopProAndMatchesCodes() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn owner = auth.registerVerifyAndLogin();
		String shop = shop(owner, null, null);
		String code = "84" + (System.nanoTime() % 100_000_000_000L);
		UUID item = item();
		jdbc.sql("INSERT INTO item_codes (code, item_id) VALUES (:c, :i)").param("c", code).param("i", item).update();
		UUID other = item();
		String csv = "codigo;precio;existencias;estado\n" + code + ";19,99;3;mint\n" + other + ";5;1;\n"
				+ "000000;1;1;\n" + code + ";gratis;1;\n";

		assertThat(send(owner, HttpMethod.POST, "/api/v1/shops/" + shop + "/products/import", json(csv)))
			.hasStatus(HttpStatus.FORBIDDEN);
		pro(admin, owner);
		assertThat(send(owner, HttpMethod.POST, "/api/v1/shops/" + shop + "/products/import", json(csv))).bodyJson()
			.satisfies(j -> {
				assertThat(j).extractingPath("$.created").isEqualTo(2);
				assertThat(j).extractingPath("$.errors[*].reason").asArray().containsExactly("not-found", "invalid-price");
			});
		// Volver a importar actualiza en lugar de duplicar
		assertThat(send(owner, HttpMethod.POST, "/api/v1/shops/" + shop + "/products/import",
				json("ean,price,stock\n" + code + ",17.50,5\n"))).bodyJson()
			.satisfies(j -> {
				assertThat(j).extractingPath("$.created").isEqualTo(0);
				assertThat(j).extractingPath("$.updated").isEqualTo(1);
			});
		assertThat(jdbc.sql("SELECT price_cents FROM shop_products WHERE shop_id = CAST(:s AS uuid) AND item_id = :i")
			.param("s", shop).param("i", item).query(Integer.class).single()).isEqualTo(1750);
	}

	@Test
	void eventsWithLimitedPlaces() throws InterruptedException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String shop = shop(owner, null, null);
		String slug = jdbc.sql("SELECT slug FROM shops WHERE id = CAST(:s AS uuid)").param("s", shop).query(String.class).single();
		String body = "{\"title\":\"Torneo de Commander\",\"startsAt\":\"" + Instant.now().plus(3, ChronoUnit.DAYS)
				+ "\",\"capacity\":1,\"priceCents\":500}";

		assertThat(send(owner, HttpMethod.POST, "/api/v1/shops/" + shop + "/events", body)).hasStatus(HttpStatus.FORBIDDEN);
		pro(admin, owner);
		String event = JsonPath.read(AuthTestSupport.contentOf(
				send(owner, HttpMethod.POST, "/api/v1/shops/" + shop + "/events", body).getResponse()), "$.id");

		assertThat(send(ana, HttpMethod.PUT, "/api/v1/shop-events/" + event + "/signup", null)).bodyJson()
			.satisfies(j -> {
				assertThat(j).extractingPath("$.signedUp").isEqualTo(true);
				assertThat(j).extractingPath("$.spotsLeft").isEqualTo(0);
			});
		assertThat(send(bob, HttpMethod.PUT, "/api/v1/shop-events/" + event + "/signup", null)).hasStatus(HttpStatus.CONFLICT);
		assertThat(mvc.get().uri("/api/v1/shops/" + slug + "/events").exchange()).bodyJson()
			.extractingPath("$[0].title")
			.isEqualTo("Torneo de Commander");
		assertThat(send(owner, HttpMethod.GET, "/api/v1/shop-events/" + event + "/signups", null)).bodyJson()
			.extractingPath("$[*].username")
			.asArray()
			.containsExactly(ana.username());

		// Cancelado: se avisa a quien se apuntó
		assertThat(send(owner, HttpMethod.POST, "/api/v1/shop-events/" + event + "/cancel", null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("CANCELLED");
		waitFor("SELECT count(*) FROM notifications n JOIN users u ON u.id = n.recipient_id WHERE u.username = '"
				+ ana.username() + "' AND n.type = 'SHOP_EVENT_CANCELLED'");
	}

	@Test
	void reviewsAfterBuyingStatsAndNearMe() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn buyer = auth.registerVerifyAndLogin();
		// Una tienda en Málaga y otra lejos
		String shop = shop(owner, 36.7213, -4.4214);
		shop(owner, 43.3623, -8.4115);
		String slug = jdbc.sql("SELECT slug FROM shops WHERE id = CAST(:s AS uuid)").param("s", shop).query(String.class).single();
		UUID item = item();
		String product = JsonPath.read(AuthTestSupport.contentOf(send(owner, HttpMethod.POST, "/api/v1/shops/" + shop + "/products",
				"{\"itemId\":\"" + item + "\",\"priceCents\":1000,\"stock\":2}").getResponse()), "$.id");
		String reservation = JsonPath.read(AuthTestSupport.contentOf(send(buyer, HttpMethod.POST,
				"/api/v1/shops/" + shop + "/products/" + product + "/reservations", "{\"quantity\":1}").getResponse()), "$.id");

		// Sin compra, no hay reseña
		assertThat(send(buyer, HttpMethod.POST, "/api/v1/reservations/" + reservation + "/review", "{\"rating\":5}"))
			.hasStatus(HttpStatus.CONFLICT);
		send(owner, HttpMethod.POST, "/api/v1/reservations/" + reservation + "/confirm", null);
		send(owner, HttpMethod.POST, "/api/v1/reservations/" + reservation + "/complete", null);
		assertThat(send(buyer, HttpMethod.GET, "/api/v1/reservations/" + reservation, null)).bodyJson()
			.extractingPath("$.canReview")
			.isEqualTo(true);
		assertThat(send(buyer, HttpMethod.POST, "/api/v1/reservations/" + reservation + "/review",
				"{\"rating\":4,\"body\":\"Muy amables\"}")).hasStatus(HttpStatus.CREATED);
		assertThat(send(buyer, HttpMethod.POST, "/api/v1/reservations/" + reservation + "/review", "{\"rating\":5}"))
			.hasStatus(HttpStatus.CONFLICT);
		mvc.get().uri("/api/v1/shops/" + slug).exchange();
		assertThat(mvc.get().uri("/api/v1/shops/" + slug).exchange()).bodyJson().satisfies(j -> {
			assertThat(j).extractingPath("$.ratingAvg").isEqualTo(4.0);
			assertThat(j).extractingPath("$.ratingCount").isEqualTo(1);
		});
		assertThat(mvc.get().uri("/api/v1/shops/" + slug + "/reviews").exchange()).bodyJson()
			.extractingPath("$[0].body")
			.isEqualTo("Muy amables");

		// Estadísticas: solo con Tienda Pro
		assertThat(send(owner, HttpMethod.GET, "/api/v1/shops/" + shop + "/stats", null)).hasStatus(HttpStatus.FORBIDDEN);
		pro(admin, owner);
		assertThat(send(owner, HttpMethod.GET, "/api/v1/shops/" + shop + "/stats", null)).bodyJson().satisfies(j -> {
			assertThat(j).extractingPath("$.views30d").isEqualTo(2);
			assertThat(j).extractingPath("$.sales30d").isEqualTo(1);
			assertThat(j).extractingPath("$.revenue30dCents").isEqualTo(1000);
		});

		// Cerca de mí: desde el centro de Málaga sale la de Málaga y no la de A Coruña
		assertThat(mvc.get().uri("/api/v1/shops?lat=36.72&lng=-4.42").exchange()).bodyJson().satisfies(j -> {
			assertThat(j).extractingPath("$[*].slug").asArray().contains(slug);
			assertThat(j).extractingPath("$[?(@.slug == '" + slug + "')].distanceKm").asArray().allSatisfy(
					d -> assertThat(((Number) d).doubleValue()).isLessThan(5));
		});
		assertThat(mvc.get().uri("/api/v1/shops?lat=36.72").exchange()).hasStatus(HttpStatus.BAD_REQUEST);
	}

	private void pro(LoggedIn admin, LoggedIn who) {
		String userId = jdbc.sql("SELECT id::text FROM users WHERE username = :u").param("u", who.username())
			.query(String.class).single();
		for (String key : new String[] { "shop.inventory.import", "shop.events", "shop.stats" }) {
			assertThat(send(admin, HttpMethod.POST, "/api/v1/admin/users/" + userId + "/entitlements",
					"{\"featureKey\":\"" + key + "\",\"enabled\":true}")).hasStatus(HttpStatus.CREATED);
		}
	}

	private String shop(LoggedIn owner, Double lat, Double lng) {
		String loc = lat == null ? "" : ",\"latitude\":" + lat + ",\"longitude\":" + lng;
		return JsonPath.read(AuthTestSupport.contentOf(send(owner, HttpMethod.POST, "/api/v1/shops",
				"{\"name\":\"Extras " + System.nanoTime() + "\"" + loc + "}").getResponse()), "$.id");
	}

	private UUID item() {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST(:type AS uuid)
				""").param("id", id).param("title", "Extra " + id).param("slug", "x-" + id).param("type", GAME_TYPE).update();
		return id;
	}

	private static String json(String csv) {
		return "{\"csv\":\"" + csv.replace("\n", "\\n") + "\"}";
	}

	private void waitFor(String countSql) throws InterruptedException {
		Instant deadline = Instant.now().plusSeconds(10);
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
