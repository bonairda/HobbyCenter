package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
 * Alertas de la lista de deseos (ADR-095): una tienda lo pone a la venta, avisa a quien lo desea
 * (respetando su precio máximo y si las quiere) y, al rebajarlo, avisa de la bajada.
 */
@IntegrationTest
class WishlistAlertsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void shopProductsAndPriceDropsNotifyWishlisters() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn carol = auth.registerVerifyAndLogin();
		LoggedIn shopOwner = auth.registerVerifyAndLogin();
		UUID item = item("Juego deseado " + UUID.randomUUID());

		for (LoggedIn who : List.of(ana, bob, carol)) {
			assertThat(send(who, "PUT", "/api/v1/me/items/" + item, "{\"inWishlist\":true}")).hasStatusOk();
		}
		// Ana solo lo quiere por 20 € o menos; Carol no quiere alertas
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + item + "/wishlist-alert",
				"{\"enabled\":true,\"maxPriceCents\":2000,\"currency\":\"EUR\"}")).bodyJson()
			.extractingPath("$.maxPriceCents")
			.isEqualTo(2000);
		send(carol, "PUT", "/api/v1/me/items/" + item + "/wishlist-alert", "{\"enabled\":false}");
		assertThat(send(bob, "GET", "/api/v1/me/items/" + item + "/wishlist-alert", null)).bodyJson()
			.extractingPath("$.enabled")
			.isEqualTo(true);

		String shop = JsonPath.read(body(send(shopOwner, "POST", "/api/v1/shops", "{\"name\":\"Tienda deseos\"}")), "$.id");
		String product = JsonPath.read(body(send(shopOwner, "POST", "/api/v1/shops/" + shop + "/products",
				"{\"itemId\":\"%s\",\"priceCents\":2500,\"stock\":1,\"visible\":true}".formatted(item))), "$.id");

		// A 25 €: solo Bob
		awaitTypes(bob, List.of("SHOP_PRODUCT"));
		// Rebaja a 19 €: Bob y ahora también Ana
		assertThat(send(shopOwner, "PUT", "/api/v1/shops/" + shop + "/products/" + product,
				"{\"itemId\":\"%s\",\"priceCents\":1900,\"stock\":1,\"visible\":true}".formatted(item))).hasStatusOk();
		awaitTypes(ana, List.of("SHOP_PRICE_DROP"));
		awaitTypes(bob, List.of("SHOP_PRODUCT", "SHOP_PRICE_DROP"));
		assertThat(kinds(carol)).isEmpty();
		assertThat(kinds(ana)).containsExactly("SHOP_PRICE_DROP");
		assertThat(JsonPath.<String>read(body(send(ana, "GET", "/api/v1/me/notifications", null)),
				"$.content[0].payload.route")).startsWith("/s/");

		// Otra rebaja el mismo día no vuelve a avisar
		send(shopOwner, "PUT", "/api/v1/shops/" + shop + "/products/" + product,
				"{\"itemId\":\"%s\",\"priceCents\":1500,\"stock\":1,\"visible\":true}".formatted(item));
		Thread.sleep(1500);
		assertThat(kinds(ana)).containsExactly("SHOP_PRICE_DROP");
	}

	private List<String> kinds(LoggedIn who) {
		return JsonPath.read(body(send(who, "GET", "/api/v1/me/notifications", null)),
				"$.content[?(@.type == 'WISHLIST_AVAILABLE')].payload.kind");
	}

	private void awaitTypes(LoggedIn who, List<String> expected) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (!kinds(who).containsAll(expected)) {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Missing alerts " + expected + ": " + kinds(who));
			}
			Thread.sleep(150);
		}
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "wa-" + id).update();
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
		request = request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
