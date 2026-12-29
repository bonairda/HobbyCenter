package com.hobbycenter.social;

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
 * Fase 8: seguir, amistad, bloqueo, feed generado desde eventos con privacidad,
 * comentarios, reacciones, menciones y notificaciones in-app con preferencias.
 */
@IntegrationTest
class SocialFlowTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void followFriendsFeedNotificationsAndBlocks() throws InterruptedException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn carol = auth.registerVerifyAndLogin();
		String celeste = id(send(admin, "POST", "/api/v1/admin/items",
				"{\"hobby\":\"gaming\",\"type\":\"GAME\",\"title\":\"Celeste %s\",\"attributes\":{}}".formatted(ana.username())));
		String hades = id(send(admin, "POST", "/api/v1/admin/items",
				"{\"hobby\":\"gaming\",\"type\":\"GAME\",\"title\":\"Hades %s\",\"attributes\":{}}".formatted(ana.username())));

		// Seguir: no a uno mismo; contadores y relación en el perfil
		assertThat(send(bob, "PUT", "/api/v1/me/following/" + bob.username(), null)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(bob, "PUT", "/api/v1/me/following/" + ana.username(), null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "PUT", "/api/v1/me/following/" + ana.username(), null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "GET", "/api/v1/users/" + ana.username(), null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.followers").isEqualTo(1);
			assertThat(json).extractingPath("$.relation.following").isEqualTo(true);
			assertThat(json).extractingPath("$.relation.friendship").isEqualTo("NONE");
		});
		assertThat(send(null, "GET", "/api/v1/users/" + ana.username() + "/followers", null)).bodyJson()
			.extractingPath("$.content[*].username")
			.asArray()
			.containsExactly(bob.username());
		awaitNotification(ana, "NEW_FOLLOWER");

		// La actividad de ana llega al feed de bob (eventos de Collection); lo privado no
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + celeste, "{\"inCollection\":true,\"trackingStatus\":\"PLAYING\"}"))
			.hasStatusOk();
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + hades, "{\"inWishlist\":true,\"visibility\":\"PRIVATE\"}"))
			.hasStatusOk();
		String feed = await(bob, "/api/v1/me/feed", body -> JsonPath.<List<String>>read(body, "$.content[*].verb")
			.containsAll(List.of("ADDED_TO_COLLECTION", "TRACKING_CHANGED")));
		assertThat(JsonPath.<List<String>>read(feed, "$.content[*].item.title")).doesNotContain("Hades " + ana.username());
		assertThat(JsonPath.<List<String>>read(feed, "$.content[?(@.verb == 'TRACKING_CHANGED')].statusLabel"))
			.containsExactly("Jugando");
		String activityId = JsonPath.<List<String>>read(feed, "$.content[?(@.verb == 'ADDED_TO_COLLECTION')].id").getFirst();
		// ana ve también su actividad privada en su propio feed
		await(ana, "/api/v1/me/feed", body -> JsonPath.<List<String>>read(body, "$.content[*].verb").contains("ADDED_TO_WISHLIST"));
		// el feed de bob incluye que sigue a ana
		assertThat(JsonPath.<List<String>>read(
				AuthTestSupport.contentOf(send(bob, "GET", "/api/v1/me/feed", null).getResponse()), "$.content[*].verb"))
			.contains("FOLLOWED");

		// Paginación por cursor
		String first = AuthTestSupport.contentOf(send(ana, "GET", "/api/v1/me/feed?size=1", null).getResponse());
		String cursor = JsonPath.read(first, "$.nextCursor");
		assertThat(cursor).isNotNull();
		String second = AuthTestSupport
			.contentOf(send(ana, "GET", "/api/v1/me/feed?size=1&cursor=" + cursor, null).getResponse());
		assertThat(JsonPath.<String>read(second, "$.content[0].id")).isNotEqualTo(JsonPath.read(first, "$.content[0].id"));

		// Todo lo de ese día en ese hobby, para el resumen de la actividad (ADR-321)
		assertThat(send(bob, "GET", "/api/v1/activities/" + activityId + "/day?zone=Europe/Madrid", null)).bodyJson()
			.extractingPath("$[*].id")
			.asArray()
			.contains(activityId);
		assertThat(send(bob, "GET", "/api/v1/activities/" + activityId + "/day?zone=Marte", null))
			.hasStatus(HttpStatus.BAD_REQUEST);

		// Reacciones, comentarios y menciones
		assertThat(send(bob, "PUT", "/api/v1/activities/" + activityId + "/reactions", "{\"reaction\":\"FIRE\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "PUT", "/api/v1/activities/" + activityId + "/reactions", "{\"reaction\":\"MEH\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(bob, "POST", "/api/v1/activities/" + activityId + "/comments",
				"{\"body\":\"¡Qué bueno! @" + carol.username() + " míralo.\"}"))
			.hasStatus(HttpStatus.CREATED);
		assertThat(send(bob, "GET", "/api/v1/activities/" + activityId, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.reactions.FIRE").isEqualTo(1);
			assertThat(json).extractingPath("$.myReaction").isEqualTo("FIRE");
			assertThat(json).extractingPath("$.commentCount").isEqualTo(1);
		});
		awaitNotification(ana, "ACTIVITY_REACTION");
		awaitNotification(ana, "ACTIVITY_COMMENT");
		awaitNotification(carol, "MENTION");

		// Preferencias: carol desactiva las menciones
		assertThat(send(carol, "PUT", "/api/v1/me/notification-preferences", "[{\"type\":\"MENTION\",\"inApp\":false}]"))
			.bodyJson()
			.extractingPath("$[?(@.type == 'MENTION')].inApp")
			.asArray()
			.containsExactly(false);
		assertThat(send(bob, "POST", "/api/v1/activities/" + activityId + "/comments",
				"{\"body\":\"Otra vez @" + carol.username() + "\"}")).hasStatus(HttpStatus.CREATED);

		// Perfil solo para amigos: bob (seguidor) deja de ver la actividad y la colección
		assertThat(send(ana, "PATCH", "/api/v1/me/profile", "{\"displayName\":\"Ana\",\"visibility\":\"FRIENDS\"}"))
			.hasStatusOk();
		assertThat(send(bob, "GET", "/api/v1/users/" + ana.username(), null)).bodyJson()
			.extractingPath("$.restricted")
			.isEqualTo(true);
		assertThat(send(bob, "GET", "/api/v1/users/" + ana.username() + "/collection", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(JsonPath.<List<String>>read(
				AuthTestSupport.contentOf(send(bob, "GET", "/api/v1/me/feed", null).getResponse()), "$.content[*].item.title"))
			.doesNotContain("Celeste " + ana.username());

		// Amistad: solicitud, notificación, aceptación
		MvcTestResult request = send(bob, "POST", "/api/v1/me/friends/requests", "{\"username\":\"" + ana.username() + "\"}");
		assertThat(request).hasStatus(HttpStatus.CREATED);
		assertThat(send(bob, "POST", "/api/v1/me/friends/requests", "{\"username\":\"" + ana.username() + "\"}"))
			.hasStatus(HttpStatus.CONFLICT);
		String requestId = id(request);
		awaitNotification(ana, "FRIEND_REQUEST");
		assertThat(send(ana, "GET", "/api/v1/me/friends/requests", null)).bodyJson()
			.extractingPath("$.incoming[0].user.username")
			.isEqualTo(bob.username());
		assertThat(send(carol, "POST", "/api/v1/me/friends/requests/" + requestId + "/accept", null))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, "POST", "/api/v1/me/friends/requests/" + requestId + "/accept", null))
			.hasStatus(HttpStatus.NO_CONTENT);
		awaitNotification(bob, "FRIEND_ACCEPTED");
		assertThat(send(bob, "GET", "/api/v1/users/" + ana.username(), null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.restricted").isEqualTo(false);
			assertThat(json).extractingPath("$.relation.friendship").isEqualTo("FRIENDS");
		});
		assertThat(send(bob, "GET", "/api/v1/users/" + ana.username() + "/collection", null)).hasStatusOk();
		assertThat(send(carol, "GET", "/api/v1/users/" + ana.username() + "/collection", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(bob, "GET", "/api/v1/me/friends", null)).bodyJson()
			.extractingPath("$[0].user.username")
			.isEqualTo(ana.username());
		assertThat(send(bob, "GET", "/api/v1/users/" + ana.username() + "/activity", null)).bodyJson()
			.extractingPath("$.content[*].verb")
			.asArray()
			.contains("ADDED_TO_COLLECTION");
		assertThat(send(carol, "GET", "/api/v1/users/" + ana.username() + "/activity", null)).hasStatus(HttpStatus.FORBIDDEN);

		// Notificaciones: no leídas, marcar todas como leídas
		// El logro del primer item se calcula aparte: sin esperarlo, puede llegar después de marcarlas
		awaitNotification(ana, "ACHIEVEMENT_UNLOCKED");
		assertThat(send(ana, "GET", "/api/v1/me/notifications/unread-count", null)).bodyJson()
			.extractingPath("$.count")
			.asNumber()
			.satisfies(n -> assertThat(n.intValue()).isGreaterThanOrEqualTo(4));
		assertThat(send(ana, "POST", "/api/v1/me/notifications/read", "{}")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "GET", "/api/v1/me/notifications/unread-count", null)).bodyJson()
			.extractingPath("$.count")
			.isEqualTo(0);
		assertThat(send(carol, "GET", "/api/v1/me/notifications", null)).bodyJson()
			.extractingPath("$.content[?(@.type == 'MENTION')]")
			.asArray()
			.hasSize(1);

		// Bloqueo: borra amistad y seguimiento, oculta perfil y actividad, impide relaciones
		assertThat(send(ana, "PUT", "/api/v1/me/blocks/" + bob.username(), null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "GET", "/api/v1/users/" + ana.username(), null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.restricted").isEqualTo(true);
			assertThat(json).extractingPath("$.relation.blockedBy").isEqualTo(true);
			assertThat(json).extractingPath("$.relation.following").isEqualTo(false);
			assertThat(json).extractingPath("$.relation.friendship").isEqualTo("NONE");
		});
		assertThat(send(bob, "PUT", "/api/v1/me/following/" + ana.username(), null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(bob, "GET", "/api/v1/activities/" + activityId, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(bob, "GET", "/api/v1/activities/" + activityId + "/day", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, "GET", "/api/v1/activities/" + activityId + "/comments", null)).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();
		assertThat(send(ana, "GET", "/api/v1/me/blocks", null)).bodyJson()
			.extractingPath("$[0].username")
			.isEqualTo(bob.username());
		assertThat(send(ana, "DELETE", "/api/v1/me/blocks/" + bob.username(), null)).hasStatus(HttpStatus.NO_CONTENT);

		// Propuesta rechazada: aviso al autor
		String proposal = id(send(carol, "POST", "/api/v1/items",
				"{\"hobby\":\"gaming\",\"type\":\"GAME\",\"title\":\"Juego inventado %s\",\"attributes\":{}}".formatted(carol.username())));
		assertThat(send(admin, "POST", "/api/v1/admin/items/" + proposal + "/reject", "{\"reason\":\"Duplicado\"}"))
			.hasStatusOk();
		String rejected = awaitNotification(carol, "PROPOSAL_REJECTED");
		assertThat(JsonPath.<List<String>>read(rejected, "$.content[?(@.type == 'PROPOSAL_REJECTED')].payload.reason"))
			.containsExactly("Duplicado");
		// Solo hubo una mención notificada a carol (la segunda estaba desactivada)
		assertThat(JsonPath.<List<Object>>read(rejected, "$.content[?(@.type == 'MENTION')]")).hasSize(1);
	}

	private String awaitNotification(LoggedIn who, String type) throws InterruptedException {
		return await(who, "/api/v1/me/notifications",
				body -> JsonPath.<List<String>>read(body, "$.content[*].type").contains(type));
	}

	private String await(LoggedIn who, String uri, Predicate<String> condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (true) {
			String body = AuthTestSupport.contentOf(send(who, "GET", uri, null).getResponse());
			if (condition.test(body)) {
				return body;
			}
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met for " + uri + ": " + body);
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
