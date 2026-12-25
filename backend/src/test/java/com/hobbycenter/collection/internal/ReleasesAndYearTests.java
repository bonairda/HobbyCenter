package com.hobbycenter.collection.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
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
 * Calendario de lanzamientos y «Tu año» (ADR-103): lo que sale este mes aparece en el calendario y
 * quien lo tiene en la wishlist recibe el aviso el día que sale; el resumen del año cuenta lo
 * terminado, lo anotado y lo reseñado, sin lo privado.
 */
@IntegrationTest
class ReleasesAndYearTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ReleaseDayAlerts releaseAlerts;

	@Autowired
	CalendarService calendar;

	@Test
	void releaseCalendarAndReleaseDayAlert() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);
		UUID item = item("Lanzamiento " + UUID.randomUUID(), today);

		assertThat(JsonPath.<List<String>>read(body(send(null, "GET",
				"/api/v1/hobbies/gaming/releases?month=" + YearMonth.from(today), null)), "$[*].id"))
			.contains(item.toString());
		assertThat(JsonPath.<List<String>>read(body(send(null, "GET",
				"/api/v1/hobbies/gaming/releases?month=" + YearMonth.from(today).plusMonths(2), null)), "$[*].id"))
			.doesNotContain(item.toString());
		assertThat(send(null, "GET", "/api/v1/hobbies/gaming/releases?month=marzo", null)).hasStatus(400);

		send(ana, "PUT", "/api/v1/me/items/" + item, "{\"inWishlist\":true}");
		assertThat(releaseAlerts.run(today)).isGreaterThanOrEqualTo(1);
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(JsonPath.<List<String>>read(
				body(send(ana, "GET", "/api/v1/me/notifications", null)),
				"$.content[?(@.type == 'WISHLIST_AVAILABLE')].payload.kind")).contains("RELEASED"));
		// Un solo aviso al día
		assertThat(releaseAlerts.run(today)).isZero();
	}

	/** ADR-244: lo que cada uno se apunta, solo suyo y de su sección, con un aviso. */
	@Test
	void ownNotesInTheCalendarOfAHobby() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);
		LocalDate day = today.plusDays(1);
		String url = "/api/v1/me/hobbies/gaming/calendar";
		String month = url + "?month=" + YearMonth.from(day);
		String id = JsonPath.read(body(send(ana, "POST", url,
				"{\"day\":\"%s\",\"time\":\"18:30\",\"title\":\" Torneo \",\"notes\":\"Llevar mando\",\"remindBefore\":1}".formatted(day))),
				"$.id");
		assertThat(send(ana, "GET", month, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[*].title").asArray().containsExactly("Torneo");
			assertThat(json).extractingPath("$[0].time").isEqualTo("18:30");
		});
		assertThat(send(bob, "GET", month, null)).bodyJson().extractingPath("$").asArray().isEmpty();
		assertThat(send(ana, "GET", month.replace("gaming", "books"), null)).bodyJson().extractingPath("$").asArray().isEmpty();
		assertThat(send(bob, "PUT", url + "/" + id, "{\"day\":\"%s\",\"title\":\"Mío\"}".formatted(day))).hasStatus(404);
		assertThat(send(bob, "DELETE", url + "/" + id, null)).hasStatus(404);
		assertThat(send(ana, "POST", url, "{\"day\":\"%s\",\"title\":\" \"}".formatted(day))).hasStatus(400);
		assertThat(send(ana, "POST", url, "{\"day\":\"%s\",\"title\":\"x\",\"time\":\"tarde\"}".formatted(day))).hasStatus(400);

		// El aviso, el día antes y una sola vez; si cambia de día, otra vez
		assertThat(calendar.send(today.minusDays(1))).isZero();
		assertThat(calendar.send(today)).isEqualTo(1);
		assertThat(calendar.send(today)).isZero();
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(JsonPath.<List<String>>read(
				body(send(ana, "GET", "/api/v1/me/notifications", null)),
				"$.content[?(@.type == 'CALENDAR_NOTE')].payload.title")).containsExactly("Torneo"));
		assertThat(send(ana, "PUT", url + "/" + id, "{\"day\":\"%s\",\"title\":\"Torneo\",\"remindBefore\":0}".formatted(today)))
			.hasStatusOk();
		assertThat(calendar.send(today)).isEqualTo(1);
		assertThat(send(ana, "DELETE", url + "/" + id, null)).hasStatus(204);
	}

	@Test
	void whatIsNotOutYetCanOnlyBePlanned() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		LocalDate release = LocalDate.now(java.time.ZoneOffset.UTC).plusDays(20);
		UUID item = item("Próximo " + UUID.randomUUID(), release);
		String mine = "/api/v1/me/items/" + item;

		for (String state : List.of("COMPLETED", "PLAYING", "DROPPED")) {
			MvcTestResult refused = send(ana, "PUT", mine, "{\"trackingStatus\":\"" + state + "\"}");
			assertThat(refused).hasStatus(422);
			assertThat(body(refused)).contains("item-not-released");
		}
		assertThat(send(ana, "PUT", mine, "{\"inCollection\":true,\"trackingStatus\":\"BACKLOG\"}")).hasStatusOk();

		// De otra app no se pierde la fila: entra como pendiente, sin progreso ni fechas
		UUID other = item("Próximo " + UUID.randomUUID(), release);
		assertThat(send(ana, "POST", "/api/v1/me/items/import", """
				{"rows":[{"itemId":"%s","data":{"inCollection":true,"trackingStatus":"COMPLETED","finishedAt":"2026-01-02"}}]}
				""".formatted(other))).bodyJson().extractingPath("$.saved").isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/items/" + other, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.trackingStatus").isEqualTo("BACKLOG");
			assertThat(json).extractingPath("$.inCollection").isEqualTo(true);
		});

		// Tampoco se puede valorar lo que nadie ha probado (ADR-180)
		String reviews = "/api/v1/items/" + item + "/reviews";
		assertThat(send(ana, "GET", reviews, null)).bodyJson().extractingPath("$.canReview").isEqualTo(false);
		MvcTestResult early = send(ana, "PUT", reviews + "/me", "{\"rating\":10}");
		assertThat(early).hasStatus(422);
		assertThat(body(early)).contains("item-not-released-review");

		// El día que sale, ya se puede
		jdbc.sql("UPDATE items SET release_date = :d WHERE id = :i")
			.param("d", Date.valueOf(LocalDate.now(java.time.ZoneOffset.UTC)))
			.param("i", item)
			.update();
		assertThat(send(ana, "PUT", mine, "{\"inCollection\":true,\"trackingStatus\":\"COMPLETED\"}")).hasStatusOk();
		assertThat(send(ana, "PUT", reviews + "/me", "{\"rating\":10}")).hasStatus(201);
	}

	@Test
	void releaseReminderTellsOnceAndIsForgotten() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		LocalDate release = LocalDate.now(java.time.ZoneOffset.UTC).plusDays(400);
		UUID item = item("Aviso " + UUID.randomUUID(), release);
		UUID out = item("Ya fuera " + UUID.randomUUID(), LocalDate.of(2020, 1, 1));
		String reminder = "/api/v1/me/items/" + item + "/release-reminder";

		assertThat(send(ana, "PUT", "/api/v1/me/items/" + out + "/release-reminder", null)).hasStatus(422);
		assertThat(send(ana, "PUT", reminder, null)).hasStatus(204);
		assertThat(send(ana, "PUT", reminder, null)).hasStatus(204);
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", "/api/v1/me/items/ids", null)), "$.reminders"))
			.containsExactly(item.toString());

		// Y está en su calendario, solo en el de su hobby (ADR-301)
		String waiting = "/api/v1/me/hobbies/gaming/calendar/reminders";
		assertThat(send(ana, "GET", waiting, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[*].id").asArray().containsExactly(item.toString());
			assertThat(json).extractingPath("$[0].releaseDate").isEqualTo(release.toString());
		});
		assertThat(send(ana, "GET", waiting.replace("gaming", "books"), null)).bodyJson().extractingPath("$").asArray().isEmpty();

		// Antes de salir, nada; aunque el servidor estuviera apagado ese día, avisa al siguiente
		assertThat(releaseAlerts.run(release.minusDays(1))).isZero();
		assertThat(releaseAlerts.run(release.plusDays(1))).isEqualTo(1);
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(JsonPath.<List<String>>read(
				body(send(ana, "GET", "/api/v1/me/notifications", null)),
				"$.content[?(@.type == 'WISHLIST_AVAILABLE')].payload.kind")).containsExactly("RELEASED"));
		assertThat(releaseAlerts.run(release.plusDays(1))).isZero();
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", "/api/v1/me/items/ids", null)), "$.reminders"))
			.isEmpty();
	}

	@Test
	void yearReviewCountsOnlyPublicThings() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		int year = LocalDate.now(java.time.ZoneOffset.UTC).getYear();
		UUID done = item("Terminado " + UUID.randomUUID(), null);
		UUID secret = item("Secreto " + UUID.randomUUID(), null);
		send(ana, "PUT", "/api/v1/me/items/" + done,
				"{\"inCollection\":true,\"trackingStatus\":\"COMPLETED\",\"finishedAt\":\"%s\"}".formatted(LocalDate.now(java.time.ZoneOffset.UTC)));
		send(ana, "PUT", "/api/v1/me/items/" + secret,
				"{\"inCollection\":true,\"trackingStatus\":\"COMPLETED\",\"visibility\":\"PRIVATE\"}");
		send(ana, "POST", "/api/v1/me/journal",
				"{\"itemId\":\"%s\",\"kind\":\"PLAY\",\"durationMinutes\":60,\"visibility\":\"PUBLIC\"}".formatted(done));
		send(ana, "POST", "/api/v1/me/journal", "{\"itemId\":\"%s\",\"kind\":\"PLAY\"}".formatted(secret));
		send(ana, "PUT", "/api/v1/items/" + done + "/reviews/me", "{\"rating\":9,\"body\":\"Muy bueno de verdad\"}");

		assertThat(send(null, "GET", "/api/v1/users/" + ana.username() + "/year/" + year, null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.collectionShown").isEqualTo(true);
				assertThat(json).extractingPath("$.completed").isEqualTo(1);
				assertThat(json).extractingPath("$.added").isEqualTo(1);
				assertThat(json).extractingPath("$.sessions").isEqualTo(1);
				assertThat(json).extractingPath("$.minutes").isEqualTo(60);
				assertThat(json).extractingPath("$.finished[0].id").isEqualTo(done.toString());
				assertThat(json).extractingPath("$.finished.length()").isEqualTo(1);
				assertThat(json).extractingPath("$.mostLogged[0].sessions").isEqualTo(1);
				assertThat(json).extractingPath("$.reviews").isEqualTo(1);
				assertThat(json).extractingPath("$.favorites[0].rating").isEqualTo(9);
				assertThat(json).extractingPath("$.privateSessions").isNull();
			});
		// A su dueño se le dice cuántas entradas privadas no se cuentan (ADR-180)
		assertThat(send(ana, "GET", "/api/v1/users/" + ana.username() + "/year/" + year, null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.sessions").isEqualTo(1);
				assertThat(json).extractingPath("$.privateSessions").isEqualTo(1);
			});
		assertThat(send(null, "GET", "/api/v1/users/" + ana.username() + "/year/" + (year + 1), null)).hasStatus(404);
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
