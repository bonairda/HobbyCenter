package com.hobbycenter.social;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.identity.application.AccountService;
import com.jayway.jsonpath.JsonPath;

/**
 * Cierre de la deuda de la Fase 8: listas privadas en la actividad, reportes de
 * actividades y comentarios, widget «Mi actividad», notificaciones en tiempo real (SSE),
 * exportación y anonimización de los datos sociales.
 */
@IntegrationTest
class SocialExtrasTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	AccountService accounts;

	@Autowired
	MockMvc mockMvc;

	@Test
	void privateListsReportsWidgetStreamExportAndAnonymization() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String game = id(send(admin, "POST", "/api/v1/admin/items",
				"{\"hobby\":\"gaming\",\"type\":\"GAME\",\"title\":\"Outer Wilds %s\",\"attributes\":{}}".formatted(ana.username())));

		// Tiempo real: bob abre el stream y recibe el contador al conectar y al llegar un aviso
		MockHttpServletResponse sse = mockMvc
			.perform(get("/api/v1/me/notifications/stream").header(HttpHeaders.AUTHORIZATION, bob.bearer()))
			.andExpect(request().asyncStarted())
			.andReturn()
			.getResponse();
		assertThat(sse.getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
		assertThat(sse.getContentAsString()).contains("event:unread").contains("{\"count\":0}");

		assertThat(send(ana, "PUT", "/api/v1/me/following/" + bob.username(), null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "PUT", "/api/v1/me/following/" + ana.username(), null)).hasStatus(HttpStatus.NO_CONTENT);
		await(() -> contentOf(sse).contains("{\"count\":1}"));

		// Lista pública en el feed de bob; al hacerla privada desaparece (ana la sigue viendo)
		String list = id(send(ana, "POST", "/api/v1/me/lists", "{\"name\":\"Favoritos de ana\",\"visibility\":\"PUBLIC\"}"));
		await(bob, "/api/v1/me/feed", body -> verbs(body).contains("CREATED_LIST"));
		assertThat(send(ana, "PATCH", "/api/v1/me/lists/" + list, "{\"name\":\"Favoritos de ana\",\"visibility\":\"PRIVATE\"}"))
			.hasStatusOk();
		assertThat(verbs(body(bob, "/api/v1/me/feed"))).doesNotContain("CREATED_LIST");
		assertThat(verbs(body(ana, "/api/v1/me/feed"))).contains("CREATED_LIST");

		// Actividad y comentario de ana; bob los reporta (no se puede reportar lo propio)
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + game, "{\"inCollection\":true}")).hasStatusOk();
		String feed = await(bob, "/api/v1/me/feed", body -> verbs(body).contains("ADDED_TO_COLLECTION"));
		String activity = JsonPath.<List<String>>read(feed, "$.content[?(@.verb == 'ADDED_TO_COLLECTION')].id").getFirst();
		// Por hobby (ADR-192): la lista, sin hobby, no sale
		String gameHobby = JsonPath.<List<String>>read(feed, "$.content[?(@.verb == 'ADDED_TO_COLLECTION')].item.hobby").getFirst();
		assertThat(verbs(body(ana, "/api/v1/me/feed?hobby=" + gameHobby))).contains("ADDED_TO_COLLECTION")
			.doesNotContain("CREATED_LIST");
		assertThat(verbs(body(ana, "/api/v1/me/feed?hobby=general"))).contains("CREATED_LIST")
			.doesNotContain("ADDED_TO_COLLECTION");
		assertThat(JsonPath.<List<String>>read(body(ana, "/api/v1/me/feed/hobbies"), "$[*].hobby")).contains(gameHobby);
		// Solo lo mío y, sin seguir a nadie, nada de los demás (antes, un error)
		assertThat(JsonPath.<List<String>>read(body(ana, "/api/v1/me/feed/hobbies?scope=MINE"), "$[*].hobby"))
			.contains(gameHobby);
		assertThat(JsonPath.<List<Object>>read(body(admin, "/api/v1/me/feed/hobbies?scope=FRIENDS"), "$")).isEmpty();
		String comment = id(send(ana, "POST", "/api/v1/activities/" + activity + "/comments", "{\"body\":\"Spam spam\"}"));
		assertThat(send(ana, "POST", "/api/v1/reports",
				"{\"targetType\":\"ACTIVITY\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(activity)))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(bob, "POST", "/api/v1/reports",
				"{\"targetType\":\"ACTIVITY\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(activity)))
			.hasStatus(HttpStatus.CREATED);
		assertThat(send(bob, "POST", "/api/v1/reports",
				"{\"targetType\":\"COMMENT\",\"targetId\":\"%s\",\"reason\":\"ABUSE\"}".formatted(comment)))
			.hasStatus(HttpStatus.CREATED);
		// Moderación ve los reportes con su enlace aunque el perfil pase a privado
		assertThat(send(ana, "PATCH", "/api/v1/me/profile", "{\"displayName\":\"Ana\",\"visibility\":\"PRIVATE\"}"))
			.hasStatusOk();
		String reports = body(admin, "/api/v1/admin/reports?automatic=false&size=100");
		assertThat(JsonPath.<List<String>>read(reports, "$.content[?(@.targetId == '%s')].targetLabel".formatted(comment)))
			.containsExactly("Spam spam");
		assertThat(JsonPath.<List<String>>read(reports, "$.content[?(@.targetId == '%s')].targetParentId".formatted(comment)))
			.containsExactly(activity);
		assertThat(JsonPath.<List<String>>read(reports, "$.content[?(@.targetId == '%s')].targetLabel".formatted(activity))
			.getFirst()).contains("Outer Wilds");
		assertThat(send(bob, "GET", "/api/v1/activities/" + activity, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(admin, "GET", "/api/v1/activities/" + activity, null)).bodyJson()
			.extractingPath("$.canDelete")
			.isEqualTo(true);
		assertThat(send(admin, "DELETE", "/api/v1/activity-comments/" + comment, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "PATCH", "/api/v1/me/profile", "{\"displayName\":\"Ana\",\"visibility\":\"PUBLIC\"}"))
			.hasStatusOk();

		// Widget «Mi actividad»
		assertThat(send(ana, "POST", "/api/v1/me/widgets/preview", "{\"widget\":\"MY_ACTIVITY\",\"config\":{\"limit\":5}}"))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.state").isEqualTo("OK");
				assertThat(json).extractingPath("$.activities[*].verb").asArray().contains("ADDED_TO_COLLECTION", "FOLLOWED");
				assertThat(json).extractingPath("$.activities[?(@.verb == 'ADDED_TO_COLLECTION')].objectTitle")
					.asArray()
					.containsExactly("Outer Wilds " + ana.username());
			});

		// El logro del primer item llega un momento después: con la cuenta ya borrada dejaría un aviso suelto
		await(ana, "/api/v1/me/notifications", b -> b.contains("ACHIEVEMENT_UNLOCKED"));

		// Exportación con los datos sociales, de actividad y de notificaciones
		MvcTestResult export = send(ana, "POST", "/api/v1/me/export", null);
		assertThat(export).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.social.following").asArray().containsExactly(bob.username());
			assertThat(json).extractingPath("$.social.followers").asArray().containsExactly(bob.username());
			assertThat(json).extractingPath("$.activity.activities").asArray().isNotEmpty();
			assertThat(json).extractingPath("$.notifications.inbox[*].type").asArray().contains("NEW_FOLLOWER");
		});

		// Anonimización: desaparecen grafo, actividad, comentarios y notificaciones de ana
		String anaId = JsonPath.read(body(ana, "/api/v1/me"), "$.id");
		assertThat(send(ana, "DELETE", "/api/v1/me", "{\"password\":\"%s\"}".formatted(AuthTestSupport.PASSWORD)))
			.hasStatus(HttpStatus.NO_CONTENT);
		jdbc.sql("UPDATE users SET deleted_at = now() - interval '60 days' WHERE id = CAST(:id AS uuid)")
			.param("id", anaId)
			.update();
		accounts.anonymizeDeletedAccounts();
		Map<String, String> counts = Map.of("follows", "follower_id = :id OR followee_id = :id", "activities",
				"actor_id = :id OR object_id = :id", "activity_comments", "author_id = :id", "notifications",
				"recipient_id = :id OR actor_id = :id");
		await(() -> counts.entrySet()
			.stream()
			.allMatch(e -> jdbc.sql("SELECT count(*) FROM " + e.getKey() + " WHERE " + e.getValue().replace(":id", "CAST(:id AS uuid)"))
				.param("id", anaId)
				.query(Long.class)
				.single() == 0));
		assertThat(verbs(body(bob, "/api/v1/me/feed"))).doesNotContain("ADDED_TO_COLLECTION");
	}

	private static List<String> verbs(String body) {
		return JsonPath.read(body, "$.content[*].verb");
	}

	private static String contentOf(MockHttpServletResponse response) {
		try {
			return response.getContentAsString();
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private String body(LoggedIn who, String uri) {
		return AuthTestSupport.contentOf(send(who, "GET", uri, null).getResponse());
	}

	private String await(LoggedIn who, String uri, Predicate<String> condition) throws InterruptedException {
		String[] last = new String[1];
		await(() -> condition.test(last[0] = body(who, uri)));
		return last[0];
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (!condition.getAsBoolean()) {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met in time");
			}
			Thread.sleep(150);
		}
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

	private static String id(MvcTestResult result) {
		return JsonPath.read(AuthTestSupport.contentOf(result.getResponse()), "$.id");
	}

}
