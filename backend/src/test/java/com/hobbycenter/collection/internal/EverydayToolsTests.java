package com.hobbycenter.collection.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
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

/** Qué toca ahora (ADR-336), aviso por precio de mercado (ADR-337), inventario (ADR-339) y enlace del calendario (ADR-340). */
@IntegrationTest
class EverydayToolsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	WishlistAlertService alerts;

	private static final LocalDate TODAY = LocalDate.now(java.time.ZoneOffset.UTC);

	@Test
	void picksSomethingThatCanBeStarted() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String next = "/api/v1/me/items/next?hobby=gaming";
		assertThat(send(ana, "GET", next, null)).hasStatus(204);
		UUID planned = item("Pendiente", null);
		UUID held = item("En pausa", null);
		UUID done = item("Hecho", null);
		UUID soon = item("Aún no sale", TODAY.plusDays(20));
		track(ana, planned, "BACKLOG");
		track(ana, held, "ON_HOLD");
		track(ana, done, "COMPLETED");
		track(ana, soon, "BACKLOG");

		String last = "";
		Set<String> seen = new HashSet<>();
		for (int i = 0; i < 6; i++) {
			String id = JsonPath.read(body(send(ana, "GET", next + (last.isEmpty() ? "" : "&not=" + last), null)), "$.itemId");
			assertThat(id).isNotEqualTo(last);
			seen.add(last = id);
		}
		assertThat(seen).containsExactlyInAnyOrder(planned.toString(), held.toString());
		// Con una sola cosa se vuelve a proponer
		track(ana, held, "COMPLETED");
		assertThat(send(ana, "GET", next + "&not=" + planned, null)).bodyJson().extractingPath("$.itemId").isEqualTo(planned.toString());
		assertThat(send(ana, "GET", "/api/v1/me/items/next?hobby=books", null)).hasStatus(204);
	}

	@Test
	void tellsWhenTheMarketPriceDropsToTheMaximum() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID item = item("Carta cara " + UUID.randomUUID(), null);
		send(ana, "PUT", "/api/v1/me/items/" + item, "{\"inWishlist\":true}");
		price(item, 3000, 5);
		String alert = "/api/v1/me/items/" + item + "/wishlist-alert";
		send(ana, "PUT", alert, "{\"enabled\":true,\"maxPriceCents\":2000,\"currency\":\"EUR\"}");
		assertThat(alerts.watchedItems()).contains(item);
		alerts.marketPrices();
		assertThat(alerted(item)).isFalse();

		price(item, 1900, 4);
		alerts.marketPrices();
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(prices(ana)).containsExactly("19.00"));
		// Sigue por debajo: ni una más
		price(item, 1800, 3);
		alerts.marketPrices();
		assertThat(jdbc.sql("SELECT count(*) FROM wishlist_alerts_sent WHERE item_id = :i").param("i", item).query(Integer.class).single()).isEqualTo(1);
		// Sube, y al volver a bajar (otro día) avisa otra vez
		price(item, 2500, 2);
		alerts.marketPrices();
		assertThat(alerted(item)).isFalse();
		jdbc.sql("UPDATE wishlist_alerts_sent SET sent_at = now() - interval '3 days' WHERE item_id = :i").param("i", item).update();
		price(item, 1500, 1);
		alerts.marketPrices();
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(prices(ana)).containsExactlyInAnyOrder("19.00", "15.00"));

		// Si al poner el máximo ya vale menos, no hay nada que avisar
		send(ana, "PUT", alert, "{\"enabled\":true,\"maxPriceCents\":1600,\"currency\":\"EUR\"}");
		assertThat(alerted(item)).isTrue();
		// Sin máximo o fuera de la lista de deseos, no se mira
		send(ana, "PUT", "/api/v1/me/items/" + item, "{\"inWishlist\":false,\"inCollection\":true}");
		assertThat(alerts.watchedItems()).doesNotContain(item);
	}

	@Test
	void theInventoryAddsUpToTheCollectionValue() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID card = card("Carta con valor", 1250);
		UUID plain = card("Carta sin valor", null);
		send(ana, "PUT", "/api/v1/me/items/" + card, "{\"inCollection\":true,\"quantity\":2,\"condition\":\"NEAR_MINT\"}");
		send(ana, "PUT", "/api/v1/me/items/" + plain, "{\"inCollection\":true,\"quantity\":1}");
		assertThat(send(ana, "POST", "/api/v1/me/items/" + card + "/copies",
				"{\"company\":\"PSA\",\"grade\":10,\"certificate\":\"123\",\"valueCents\":9000,\"currency\":\"EUR\"}")).hasStatus2xxSuccessful();
		assertThat(send(ana, "GET", "/api/v1/me/items/inventory?hobby=tcg", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.valueCents").isEqualTo(10250);
			assertThat(json).extractingPath("$.copies").isEqualTo(3);
			assertThat(json).extractingPath("$.unvalued").isEqualTo(1);
			assertThat(json).extractingPath("$.lines[0].title").isEqualTo("Carta con valor");
			assertThat(json).extractingPath("$.lines[0].condition").isEqualTo("NEAR_MINT");
			assertThat(json).extractingPath("$.lines[0].grades[0]").isEqualTo("PSA 10 · 123");
		});
		assertThat(send(ana, "GET", "/api/v1/me/items/value?hobby=tcg", null)).bodyJson().extractingPath("$.valueCents").isEqualTo(10250);
	}

	@Test
	void theCalendarLinkCanBeReadWithoutSignInUntilItIsRemoved() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		send(ana, "POST", "/api/v1/me/hobbies/gaming/calendar",
				"{\"day\":\"%s\",\"time\":\"18:30\",\"title\":\"Torneo; final, en casa\"}".formatted(TODAY.plusDays(1)));
		UUID wished = item("Juego que viene", TODAY.plusDays(30));
		send(ana, "PUT", "/api/v1/me/items/" + wished, "{\"inWishlist\":true}");
		assertThat(send(ana, "GET", "/api/v1/me/calendar-feed", null)).bodyJson().extractingPath("$.active").isEqualTo(false);

		String path = JsonPath.read(body(send(ana, "POST", "/api/v1/me/calendar-feed", null)), "$.path");
		MvcTestResult read = send(null, "GET", path, null);
		assertThat(read).hasStatusOk().hasContentTypeCompatibleWith("text/calendar");
		String day = java.time.format.DateTimeFormatter.BASIC_ISO_DATE.format(TODAY.plusDays(1));
		assertThat(body(read)).startsWith("BEGIN:VCALENDAR\r\n")
			.contains("SUMMARY:Torneo\\; final\\, en casa\r\n", "DTSTART:" + day + "T183000\r\n", "SUMMARY:Out: Juego que viene\r\n")
			.endsWith("END:VCALENDAR\r\n");
		assertThat(send(ana, "GET", "/api/v1/me/calendar-feed", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.active").isEqualTo(true);
			assertThat(json).extractingPath("$.readAt").isNotNull();
		});
		// El enlace no queda guardado tal cual
		String token = path.substring(path.lastIndexOf('/') + 1).replace(".ics", "");
		assertThat(jdbc.sql("SELECT count(*) FROM calendar_feeds WHERE token_hash = :t").param("t", token).query(Integer.class).single()).isZero();

		// Otro enlace deja sin valor el anterior, y quitarlo, todos
		String second = JsonPath.read(body(send(ana, "POST", "/api/v1/me/calendar-feed", null)), "$.path");
		assertThat(send(null, "GET", path, null)).hasStatus(404);
		assertThat(send(null, "GET", second, null)).hasStatusOk();
		assertThat(send(ana, "DELETE", "/api/v1/me/calendar-feed", null)).hasStatus(204);
		assertThat(send(null, "GET", second, null)).hasStatus(404);
	}

	@Test
	void longLinesAreFoldedByBytes() {
		StringBuilder out = new StringBuilder();
		CalendarFeedService.line(out, "SUMMARY:" + "ñ".repeat(100) + "🎲");
		assertThat(out.toString().split("\r\n")).allSatisfy(
				l -> assertThat(l.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThanOrEqualTo(75));
		assertThat(out.toString().replace("\r\n ", "")).isEqualTo("SUMMARY:" + "ñ".repeat(100) + "🎲\r\n");
	}

	private void track(LoggedIn who, UUID item, String state) {
		assertThat(send(who, "PUT", "/api/v1/me/items/" + item, "{\"trackingStatus\":\"" + state + "\"}")).hasStatusOk();
	}

	private void price(UUID item, long cents, int daysAgo) {
		jdbc.sql("INSERT INTO item_price_days (item_id, day, currency, price_cents) VALUES (:i, :d, 'EUR', :c)")
			.param("i", item)
			.param("d", Date.valueOf(TODAY.minusDays(daysAgo)))
			.param("c", cents)
			.update();
	}

	private boolean alerted(UUID item) {
		return jdbc.sql("SELECT market_alerted_at IS NOT NULL FROM wishlist_alert_settings WHERE item_id = :i").param("i", item).query(Boolean.class).single();
	}

	private List<String> prices(LoggedIn who) {
		return JsonPath.read(body(send(who, "GET", "/api/v1/me/notifications", null)), "$.content[?(@.payload.kind == 'MARKET_PRICE')].payload.price");
	}

	private UUID card(String title, Integer cents) {
		UUID id = item(title, null);
		jdbc.sql("""
				UPDATE items SET content_type_id = t.id, hobby_id = t.hobby_id, attributes = CAST(:a AS jsonb)
				FROM content_types t WHERE items.id = :id AND t.id = CAST('01900000-0000-7000-8000-000000000902' AS uuid)
				""")
			.param("id", id)
			.param("a", cents == null ? "{}" : "{\"marketPrice\": {\"amount\": %d, \"currency\": \"EUR\"}}".formatted(cents))
			.update();
		return id;
	}

	private UUID item(String title, LocalDate release) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, release_date)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED', :release FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""")
			.param("id", id)
			.param("title", title)
			.param("slug", "rel-" + id)
			.param("release", release == null ? null : Date.valueOf(release), java.sql.Types.DATE)
			.update();
		return id;
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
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
