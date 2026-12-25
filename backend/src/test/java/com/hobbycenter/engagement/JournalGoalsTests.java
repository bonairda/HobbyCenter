package com.hobbycenter.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.LocalDate;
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
 * Diario y retos anuales (ADR-102): las entradas del diario cuentan para el reto de sesiones; al
 * cumplirlo llega un aviso y el logro «Reto cumplido»; la entrada pública sale en la actividad.
 */
@IntegrationTest
class JournalGoalsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void journalEntriesFulfilTheGoal() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID item = item("Juego del diario " + UUID.randomUUID());
		int year = LocalDate.now(java.time.ZoneOffset.UTC).getYear();

		String goal = JsonPath.read(body(send(ana, "POST", "/api/v1/me/goals",
				"{\"metric\":\"SESSIONS\",\"target\":2}")), "$.id");
		assertThat(send(ana, "POST", "/api/v1/me/goals", "{\"metric\":\"SESSIONS\",\"target\":5}")).hasStatus(409);
		assertThat(send(ana, "GET", "/api/v1/me/goals", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.year").isEqualTo(year);
			assertThat(json).extractingPath("$.goals[0].progress").isEqualTo(0);
			assertThat(json).extractingPath("$.goals[0].reachedAt").isNull();
		});

		// Dos entradas: una partida pública con quién y quién ganó, y otra privada
		assertThat(send(ana, "POST", "/api/v1/me/journal", """
				{"itemId":"%s","kind":"PLAY","durationMinutes":90,"visibility":"PUBLIC",
				 "players":[{"name":"Ana","winner":true},{"name":"Luis","winner":false}],"notes":"Remontada"}
				""".formatted(item))).hasStatus(201);
		assertThat(send(ana, "POST", "/api/v1/me/journal", "{\"itemId\":\"%s\",\"kind\":\"PLAY\",\"durationMinutes\":30}"
			.formatted(item))).hasStatus(201);
		assertThat(send(ana, "POST", "/api/v1/me/journal", "{\"itemId\":\"%s\",\"kind\":\"PLAY\",\"day\":\"%s\"}"
			.formatted(item, LocalDate.now(java.time.ZoneOffset.UTC).plusDays(5)))).hasStatus(422);

		assertThat(send(ana, "GET", "/api/v1/me/journal?itemId=" + item, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.sessions").isEqualTo(2);
			assertThat(json).extractingPath("$.minutes").isEqualTo(120);
			assertThat(json).extractingPath("$.entries[?(@.notes == 'Remontada')].players[0].winner").asArray()
				.containsExactly(true);
		});

		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(send(ana, "GET", "/api/v1/me/goals", null))
			.bodyJson()
			.extractingPath("$.goals[0].reachedAt")
			.isNotNull());
		assertThat(send(ana, "GET", "/api/v1/me/goals", null)).bodyJson()
			.extractingPath("$.goals[0].progress")
			.isEqualTo(2);
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			String inbox = body(send(ana, "GET", "/api/v1/me/notifications", null));
			assertThat(JsonPath.<List<String>>read(inbox, "$.content[*].type")).contains("GOAL_REACHED");
			String achievements = body(send(ana, "GET", "/api/v1/users/" + ana.username() + "/achievements", null));
			assertThat(JsonPath.<List<String>>read(achievements, "$.achievements[?(@.unlockedAt)].code"))
				.contains("GOAL_REACHED_1");
		});

		// La partida pública sale en la actividad; la privada, no
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(JsonPath.<List<String>>read(
				body(send(null, "GET", "/api/v1/users/" + ana.username() + "/activity", null)),
				"$.content[?(@.verb == 'LOGGED')].id")).hasSize(1));

		// Subir la meta reabre el reto; borrarlo lo quita
		assertThat(send(null, "GET", "/api/v1/users/" + ana.username() + "/goals", null)).hasStatus(200);
		assertThat(send(ana, "PUT", "/api/v1/me/goals/" + goal, "{\"target\":10}")).bodyJson()
			.extractingPath("$.reachedAt")
			.isNull();
		assertThat(send(ana, "DELETE", "/api/v1/me/goals/" + goal, null)).hasStatus(204);
		assertThat(send(ana, "GET", "/api/v1/users/" + ana.username() + "/goals", null)).bodyJson()
			.extractingPath("$.goals.length()")
			.isEqualTo(0);
	}

	/** Cada hobby ofrece los suyos: terminar un juego no es completarlo; y uno propio se cuenta a mano (ADR-316). */
	@Test
	void goalsOfAHobbyAndYourOwn() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", "/api/v1/goal-kinds?hobby=gaming", null)), "$[*].code"))
			.startsWith("FINISH", "COMPLETE");
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", "/api/v1/goal-kinds?hobby=tcg", null)), "$[*].metric"))
			.containsOnly("ADDED");

		String finish = "{\"hobby\":\"gaming\",\"metric\":\"FINISHED\",\"kind\":\"FINISH\",\"target\":3}";
		assertThat(send(ana, "POST", "/api/v1/me/goals", finish)).hasStatus(201)
			.bodyJson()
			.extractingPath("$.label")
			.isEqualTo("Finish 3 games");
		assertThat(send(ana, "POST", "/api/v1/me/goals", finish)).hasStatus(409);
		assertThat(send(ana, "POST", "/api/v1/me/goals", finish.replace("FINISHED", "COMPLETED").replace("FINISH\"", "COMPLETE\"")))
			.hasStatus(201);
		assertThat(send(ana, "POST", "/api/v1/me/goals", finish.replace("\"FINISH\"", "\"READ\""))).hasStatus(400);

		// Uno terminado y otro completado: los dos están terminados, solo uno completado
		for (String status : List.of("FINISHED", "COMPLETED")) {
			UUID game = item("Juego " + status);
			jdbc.sql("UPDATE items SET content_type_id = t.id, hobby_id = t.hobby_id FROM content_types t JOIN hobbies h ON h.id = t.hobby_id WHERE items.id = :i AND h.slug = 'gaming' AND t.code = 'GAME'")
				.param("i", game)
				.update();
			assertThat(send(ana, "PUT", "/api/v1/me/items/" + game, "{\"trackingStatus\":\"%s\"}".formatted(status)))
				.hasStatus2xxSuccessful()
				.bodyJson()
				.extractingPath("$.finishedAt")
				.isNotNull();
		}
		String mine = body(send(ana, "GET", "/api/v1/me/goals", null));
		assertThat(JsonPath.<List<Integer>>read(mine, "$.goals[?(@.metric == 'FINISHED')].progress")).containsExactly(2);
		assertThat(JsonPath.<List<Integer>>read(mine, "$.goals[?(@.metric == 'COMPLETED')].progress")).containsExactly(1);

		assertThat(send(ana, "POST", "/api/v1/me/goals", "{\"hobby\":\"gaming\",\"metric\":\"CUSTOM\",\"target\":2}"))
			.hasStatus(400);
		String own = body(send(ana, "POST", "/api/v1/me/goals",
				"{\"hobby\":\"gaming\",\"metric\":\"CUSTOM\",\"title\":\"Pasarme un juego sin morir\",\"target\":2}"));
		assertThat(JsonPath.<String>read(own, "$.label")).isEqualTo("Pasarme un juego sin morir");
		assertThat(send(ana, "POST", "/api/v1/me/goals",
				"{\"hobby\":\"gaming\",\"metric\":\"CUSTOM\",\"title\":\"pasarme un juego SIN morir\",\"target\":5}"))
			.hasStatus(409);
		String count = "/api/v1/me/goals/" + JsonPath.<String>read(own, "$.id") + "/count";
		assertThat(send(ana, "PUT", count, "{\"done\":1}")).bodyJson().extractingPath("$.reachedAt").isNull();
		assertThat(send(ana, "PUT", count, "{\"done\":2}")).bodyJson().extractingPath("$.reachedAt").isNotNull();
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "jr-" + id).update();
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
