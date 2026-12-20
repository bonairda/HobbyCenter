package com.hobbycenter.community;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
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
 * Fase 10: comunidades públicas y privadas, membresía y roles, foros, topics y posts,
 * moderación de comunidad, avisos, actividad, reportes, límites y datos personales.
 */
@IntegrationTest
class CommunityFlowTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void communitiesForumsModerationAndNotifications() throws InterruptedException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn carol = auth.registerVerifyAndLogin();
		LoggedIn dave = auth.registerVerifyAndLogin();

		// Comunidad pública de Gaming: ana es la dueña y tiene un foro «General»
		MvcTestResult created = send(ana, "POST", "/api/v1/communities",
				"{\"name\":\"Retro Gamers " + ana.username() + "\",\"description\":\"Clásicos\",\"hobby\":\"gaming\",\"visibility\":\"PUBLIC\"}");
		assertThat(created).hasStatus(HttpStatus.CREATED);
		String slug = JsonPath.read(body(created), "$.slug");
		assertThat(JsonPath.<Boolean>read(body(created), "$.isOwner")).isTrue();
		String forum = JsonPath.<List<String>>read(body(created), "$.forums[?(@.name == 'General')].id").getFirst();
		assertThat(send(null, "GET", "/api/v1/communities?hobby=gaming&q=retro", null)).bodyJson()
			.extractingPath("$.content[*].slug")
			.asArray()
			.contains(slug);

		// Sin ser miembro se lee pero no se escribe; al unirse, sí
		assertThat(send(null, "GET", "/api/v1/forums/" + forum + "/topics", null)).hasStatusOk();
		assertThat(send(bob, "POST", "/api/v1/forums/" + forum + "/topics", "{\"title\":\"Hola\",\"body\":\"Primer tema\"}"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(bob, "POST", "/api/v1/communities/" + slug + "/membership", null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("ACTIVE");
		assertThat(send(ana, "PUT", "/api/v1/me/following/" + bob.username(), null)).hasStatus(HttpStatus.NO_CONTENT);
		String topic = JsonPath.read(body(send(bob, "POST", "/api/v1/forums/" + forum + "/topics",
				"{\"title\":\"¿Mejor plataformas de los 90?\",\"body\":\"Yo voto por Super Metroid.\"}")), "$.id");
		String firstPost = JsonPath.read(body(send(null, "GET", "/api/v1/topics/" + topic, null)), "$.posts[0].id");

		// ana responde citando y mencionando a bob: un solo aviso, el de la mención (ADR-193)
		assertThat(send(ana, "POST", "/api/v1/topics/" + topic + "/posts",
				"{\"body\":\"Buena elección @" + bob.username() + "\",\"replyToId\":\"" + firstPost + "\"}"))
			.hasStatus(HttpStatus.CREATED);
		String notifications = await(bob, "/api/v1/me/notifications",
				b -> JsonPath.<List<String>>read(b, "$.content[*].type").contains("COMMUNITY_MENTION"));
		assertThat(JsonPath.<List<String>>read(notifications, "$.content[*].type")).doesNotContain("COMMUNITY_REPLY");
		assertThat(JsonPath.<List<String>>read(notifications, "$.content[?(@.type == 'COMMUNITY_MENTION')].payload.communitySlug"))
			.containsExactly(slug);
		// El topic de una comunidad pública sale en la actividad de quien sigue a bob
		await(ana, "/api/v1/me/feed", b -> JsonPath.<List<String>>read(b, "$.content[*].verb").contains("POSTED_TOPIC"));
		assertThat(send(bob, "GET", "/api/v1/topics/" + topic, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.posts").asArray().hasSize(2);
			assertThat(json).extractingPath("$.posts[1].replyToAuthor").isEqualTo(bob.username());
			assertThat(json).extractingPath("$.canReply").isEqualTo(true);
			assertThat(json).extractingPath("$.canModerate").isEqualTo(false);
		});

		// Moderación: ana fija y cierra; bob ya no responde; dave pasa a moderador
		assertThat(send(bob, "PATCH", "/api/v1/topics/" + topic, "{\"locked\":true}")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(ana, "PATCH", "/api/v1/topics/" + topic, "{\"pinned\":true,\"locked\":true}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "POST", "/api/v1/topics/" + topic + "/posts", "{\"body\":\"¿Y ahora?\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(dave, "POST", "/api/v1/communities/" + slug + "/membership", null)).hasStatusOk();
		assertThat(send(bob, "PUT", "/api/v1/communities/" + slug + "/members/" + dave.username(), "{\"role\":\"MODERATOR\"}"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(ana, "PUT", "/api/v1/communities/" + slug + "/members/" + dave.username(), "{\"role\":\"MODERATOR\"}"))
			.hasStatusOk();
		assertThat(send(dave, "PATCH", "/api/v1/topics/" + topic, "{\"locked\":false}")).hasStatus(HttpStatus.NO_CONTENT);

		// Editar el propio post y borrado por moderación
		String bobReply = JsonPath.read(body(send(bob, "POST", "/api/v1/topics/" + topic + "/posts", "{\"body\":\"Spam spam\"}")), "$.id");
		assertThat(send(bob, "PATCH", "/api/v1/posts/" + bobReply, "{\"body\":\"Spam corregido\"}")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "PATCH", "/api/v1/posts/" + bobReply, "{\"body\":\"No es tuyo\"}")).hasStatus(HttpStatus.FORBIDDEN);

		// Reportar un post: la cola de moderación enlaza al topic
		assertThat(send(dave, "POST", "/api/v1/reports",
				"{\"targetType\":\"POST\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(bobReply))).hasStatus(HttpStatus.CREATED);
		assertThat(send(bob, "POST", "/api/v1/reports",
				"{\"targetType\":\"POST\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(bobReply)))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		String reports = body(send(admin, "GET", "/api/v1/admin/reports?automatic=false&size=100", null));
		assertThat(JsonPath.<List<String>>read(reports, "$.content[?(@.targetId == '%s')].targetPath".formatted(bobReply)))
			.containsExactly("/c/" + slug + "/t/" + topic + "#post-" + bobReply);

		assertThat(send(dave, "DELETE", "/api/v1/posts/" + bobReply, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(null, "GET", "/api/v1/topics/" + topic, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.pinned").isEqualTo(true);
			assertThat(json).extractingPath("$.posts[2].deleted").isEqualTo(true);
			assertThat(json).extractingPath("$.posts[2].body").isNull();
		});

		// Expulsión: bob no escribe ni vuelve a entrar
		assertThat(send(dave, "PUT", "/api/v1/communities/" + slug + "/members/" + bob.username(), "{\"status\":\"BANNED\"}"))
			.hasStatusOk();
		assertThat(send(bob, "POST", "/api/v1/topics/" + topic + "/posts", "{\"body\":\"Hola\"}")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(bob, "POST", "/api/v1/communities/" + slug + "/membership", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(bob, "GET", "/api/v1/communities/" + slug + "/members?status=BANNED", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(dave, "GET", "/api/v1/communities/" + slug + "/members?status=BANNED", null)).bodyJson()
			.extractingPath("$[0].user.username")
			.isEqualTo(bob.username());
		assertThat(send(ana, "DELETE", "/api/v1/communities/" + slug + "/membership", null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

		// Comunidad privada: solicitud, aviso a la dueña, aprobación
		String privateSlug = JsonPath.read(body(send(carol, "POST", "/api/v1/communities",
				"{\"name\":\"Club privado " + carol.username() + "\",\"visibility\":\"PRIVATE\"}")), "$.slug");
		assertThat(send(null, "GET", "/api/v1/communities/" + privateSlug, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.canRead").isEqualTo(false);
			assertThat(json).extractingPath("$.forums").asArray().isEmpty();
		});
		String privateForum = JsonPath.read(body(send(carol, "GET", "/api/v1/communities/" + privateSlug, null)), "$.forums[0].id");
		assertThat(send(bob, "GET", "/api/v1/forums/" + privateForum + "/topics", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(bob, "POST", "/api/v1/communities/" + privateSlug + "/membership", null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("PENDING");
		await(carol, "/api/v1/me/notifications",
				b -> JsonPath.<List<String>>read(b, "$.content[*].type").contains("COMMUNITY_JOIN_REQUEST"));
		assertThat(send(carol, "PUT", "/api/v1/communities/" + privateSlug + "/members/" + bob.username(), "{\"status\":\"ACTIVE\"}"))
			.hasStatusOk();
		await(bob, "/api/v1/me/notifications",
				b -> JsonPath.<List<String>>read(b, "$.content[*].type").contains("COMMUNITY_JOIN_APPROVED"));
		assertThat(send(bob, "GET", "/api/v1/forums/" + privateForum + "/topics", null)).hasStatusOk();
		send(bob, "POST", "/api/v1/forums/" + privateForum + "/topics", "{\"title\":\"Secreto\",\"body\":\"Solo miembros\"}");
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", "/api/v1/me/feed", null)), "$.content[*].topic.title"))
			.doesNotContain("Secreto");
		assertThat(send(bob, "GET", "/api/v1/me/communities", null)).bodyJson()
			.extractingPath("$[*].slug")
			.asArray()
			.contains(privateSlug);

		// Límite de comunidades propias (3 en FREE)
		send(ana, "POST", "/api/v1/communities", "{\"name\":\"Segunda " + ana.username() + "\"}");
		send(ana, "POST", "/api/v1/communities", "{\"name\":\"Tercera " + ana.username() + "\"}");
		assertThat(send(ana, "POST", "/api/v1/communities", "{\"name\":\"Cuarta " + ana.username() + "\"}"))
			.hasStatus(HttpStatus.FORBIDDEN);

		// Exportación de datos personales
		assertThat(send(bob, "POST", "/api/v1/me/export", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.communities.topics[*].title").asArray().contains("Secreto");
			assertThat(json).extractingPath("$.communities.memberships").asArray().isNotEmpty();
		});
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
