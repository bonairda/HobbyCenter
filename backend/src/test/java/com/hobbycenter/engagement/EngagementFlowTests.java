package com.hobbycenter.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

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
 * Fase 12: reseñas con nota media, logros por eventos y en administración, estadísticas
 * con privacidad, actividad, avisos, reportes, widget y exportación.
 */
@IntegrationTest
class EngagementFlowTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void reviewsAchievementsStatsAndModeration() throws InterruptedException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID game = gameItem("Quasar Drift");

		// Colección → logro «Primera pieza» por evento, con aviso que enlaza a las estadísticas
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + game,
				"{\"inCollection\":true,\"trackingStatus\":\"COMPLETED\",\"personalRating\":9}")).hasStatusOk();
		String inbox = await(ana, "/api/v1/me/notifications",
				b -> JsonPath.<List<String>>read(b, "$.content[*].payload.code").contains("FIRST_ITEM"));
		assertThat(JsonPath.<List<String>>read(inbox, "$.content[?(@.payload.code == 'FIRST_ITEM')].type"))
			.containsExactly("ACHIEVEMENT_UNLOCKED");

		// Reseñas: sin sesión se leen; validación; crear (201) y editar (200)
		String uri = "/api/v1/items/" + game + "/reviews";
		assertThat(send(null, "GET", uri, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.summary.count").isEqualTo(0);
			assertThat(json).extractingPath("$.canReview").isEqualTo(false);
		});
		assertThat(send(null, "PUT", uri + "/me", "{\"rating\":8}")).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(send(ana, "PUT", uri + "/me", "{\"rating\":11}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "PUT", uri + "/me",
				"{\"rating\":8,\"title\":\"Una joya\",\"body\":\"El final sorprende.\",\"containsSpoilers\":true}"))
			.hasStatus(HttpStatus.CREATED);
		assertThat(send(ana, "PUT", uri + "/me",
				"{\"rating\":9,\"title\":\"Una joya\",\"body\":\"El final sorprende.\",\"containsSpoilers\":true}"))
			.hasStatus(HttpStatus.OK)
			.bodyJson()
			.extractingPath("$.rating")
			.isEqualTo(9);
		assertThat(send(bob, "PUT", uri + "/me", "{\"rating\":6}")).hasStatus(HttpStatus.CREATED);
		// Solo las de unas estrellas: un 9 son cuatro y media, que cuenta en las de cinco (ADR-304)
		assertThat(send(bob, "GET", uri + "?stars=5", null)).bodyJson().extractingPath("$.totalElements").isEqualTo(1);
		assertThat(send(bob, "GET", uri + "?stars=4", null)).bodyJson().extractingPath("$.totalElements").isEqualTo(0);
		assertThat(send(bob, "GET", uri + "?stars=6", null)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(bob, "GET", uri, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.summary.count").isEqualTo(2);
			assertThat(json).extractingPath("$.summary.average").isEqualTo(7.5);
			assertThat(json).extractingPath("$.summary.distribution[5]").isEqualTo(1);
			assertThat(json).extractingPath("$.summary.distribution[8]").isEqualTo(1);
			assertThat(json).extractingPath("$.canReview").isEqualTo(true);
			assertThat(json).extractingPath("$.mine.rating").isEqualTo(6);
			assertThat(json).extractingPath("$.content[*].author.username").asArray().containsExactly(ana.username());
			assertThat(json).extractingPath("$.content[0].containsSpoilers").isEqualTo(true);
		});
		String anaReview = JsonPath.read(body(send(ana, "GET", uri, null)), "$.mine.id");
		assertThat(send(null, "GET", "/api/v1/users/" + bob.username() + "/reviews", null)).bodyJson()
			.extractingPath("$.content[0].item.title")
			.isEqualTo("Quasar Drift");

		// La reseña nueva sale en la actividad (una sola vez, aunque se edite) y da su logro
		await(null, "/api/v1/users/" + ana.username() + "/activity",
				b -> JsonPath.<List<String>>read(b, "$.content[*].verb").contains("REVIEWED"));
		await(ana, "/api/v1/me/notifications",
				b -> JsonPath.<List<String>>read(b, "$.content[*].payload.code").contains("FIRST_REVIEW"));
		assertThat(JsonPath.<List<String>>read(body(send(null, "GET", "/api/v1/users/" + ana.username() + "/activity", null)),
				"$.content[?(@.verb == 'REVIEWED')].statusLabel")).containsExactly("★★★★");

		// Estadísticas: el dueño ve su colección; sin sesión, solo si la muestra
		assertThat(send(ana, "GET", "/api/v1/users/" + ana.username() + "/stats", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.self").isEqualTo(true);
			assertThat(json).extractingPath("$.collection.collection").isEqualTo(1);
			assertThat(json).extractingPath("$.collection.completed").isEqualTo(1);
			assertThat(json).extractingPath("$.collection.personalRatings[8]").isEqualTo(1);
			assertThat(json).extractingPath("$.collection.addedPerMonth.length()").isEqualTo(12);
			assertThat(json).extractingPath("$.collection.hobbies[0].slug").isEqualTo("gaming");
			assertThat(json).extractingPath("$.collection.hobbies[0].reviews").isEqualTo(1);
			assertThat(json).extractingPath("$.reviews.average").isEqualTo(9.0);
			assertThat(json).extractingPath("$.achievements").isEqualTo(2);
		});
		assertThat(send(ana, "PATCH", "/api/v1/me/settings", """
				{"language":"es","theme":"SYSTEM","timezone":"Europe/Madrid",
				 "privacy":{"showCollection":false,"showWishlist":true,"showLists":true,"showActivity":true}}
				""")).hasStatusOk();
		assertThat(send(null, "GET", "/api/v1/users/" + ana.username() + "/stats", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.self").isEqualTo(false);
			assertThat(json).extractingPath("$.collection").isNull();
			assertThat(json).extractingPath("$.reviews.count").isEqualTo(1);
		});

		// Logros: otros solo ven los desbloqueados; el dueño también los pendientes con progreso
		assertThat(send(null, "GET", "/api/v1/users/" + ana.username() + "/achievements", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.achievements[*].code").asArray().containsExactlyInAnyOrder("FIRST_ITEM",
						"FIRST_REVIEW");
				assertThat(json).extractingPath("$.achievements[0].progress").isNull();
			});
		String mine = body(send(ana, "GET", "/api/v1/users/" + ana.username() + "/achievements", null));
		assertThat(JsonPath.<Integer>read(mine, "$.unlocked")).isEqualTo(2);
		assertThat(JsonPath.<List<Integer>>read(mine, "$.achievements[?(@.code == 'COLLECTOR_25')].progress"))
			.containsExactly(1);
		assertThat(JsonPath.<Integer>read(mine, "$.points")).isEqualTo(10);

		// Administración: crear un logro se concede a quien ya cumple la regla al consultar
		String code = "TWO_" + Long.toString(System.nanoTime(), 36).toUpperCase();
		String request = "{\"code\":\"%s\",\"name\":{\"es\":\"Reseñista\",\"en\":\"Reviewer\"},\"metric\":\"REVIEWS\",\"threshold\":1,\"points\":7}";
		assertThat(send(ana, "POST", "/api/v1/admin/achievements", request.formatted(code))).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "POST", "/api/v1/admin/achievements", request.formatted("bad code")))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, "POST", "/api/v1/admin/achievements",
				"{\"code\":\"X_1\",\"name\":{\"es\":\"X\"},\"metric\":\"REVIEWS\",\"threshold\":0}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		String created = body(send(admin, "POST", "/api/v1/admin/achievements", request.formatted(code)));
		assertThat(JsonPath.<String>read(created, "$.metric")).isEqualTo("REVIEWS");
		assertThat(send(admin, "POST", "/api/v1/admin/achievements", request.formatted(code))).hasStatus(HttpStatus.CONFLICT);
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", "/api/v1/users/" + ana.username() + "/achievements", null)),
				"$.achievements[?(@.unlockedAt)].code")).contains(code);
		String id = JsonPath.read(created, "$.id");
		assertThat(send(admin, "GET", "/api/v1/admin/achievements", null)).bodyJson()
			.extractingPath("$[?(@.id == '" + id + "')].unlockedCount")
			.asArray()
			.containsExactly(1); // solo ana, que lo consultó; bob lo recibirá con su próximo evento o consulta

		// Widget «Logros»
		assertThat(send(ana, "POST", "/api/v1/me/widgets/preview", "{\"widget\":\"ACHIEVEMENTS\",\"config\":{\"limit\":3}}"))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.state").isEqualTo("OK");
				assertThat(json).extractingPath("$.achievements.length()").isEqualTo(3);
			});

		// Reporte de una reseña resuelto borrándola: desaparece y también su actividad
		assertThat(send(ana, "POST", "/api/v1/reports",
				"{\"targetType\":\"REVIEW\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(anaReview)))
			.hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
		String report = JsonPath.read(body(send(bob, "POST", "/api/v1/reports",
				"{\"targetType\":\"REVIEW\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(anaReview))), "$.id");
		assertThat(send(admin, "GET", "/api/v1/admin/reports?status=OPEN&size=100", null)).bodyJson()
			.extractingPath("$.content[?(@.id == '" + report + "')].targetPath")
			.asArray()
			.containsExactly("/h/gaming/items/" + game + "#review-" + anaReview);
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + report + "/resolve", "{\"removeContent\":true}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(null, "GET", uri, null)).bodyJson().extractingPath("$.summary.count").isEqualTo(1);
		await(null, "/api/v1/users/" + ana.username() + "/activity",
				b -> !JsonPath.<List<String>>read(b, "$.content[*].verb").contains("REVIEWED"));

		// Borrar la propia reseña y exportación RGPD
		assertThat(send(bob, "DELETE", uri + "/me", null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "DELETE", uri + "/me", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, "POST", "/api/v1/me/export", null)).bodyJson()
			.extractingPath("$.engagement.achievements[*].code")
			.asArray()
			.contains("FIRST_ITEM", "FIRST_REVIEW");
	}

	private UUID gameItem(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				VALUES (:id, '01900000-0000-7000-8000-000000000701', '01900000-0000-7000-8000-000000000702', 1,
				        :title, :slug, 'ADMIN', 'PUBLISHED')
				""").param("id", id).param("title", title).param("slug", "game-" + id).update();
		return id;
	}

	private String await(LoggedIn who, String uri, Predicate<String> condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (true) {
			String b = body(send(who, "GET", uri, null));
			if (condition.test(b)) {
				return b;
			}
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met for " + uri + ": " + b);
			}
			Thread.sleep(150);
		}
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "PATCH" -> mvc.patch().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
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
