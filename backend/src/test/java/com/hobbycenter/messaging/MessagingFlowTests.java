package com.hobbycenter.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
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
 * Mensajes directos (ADR-094): conversación, bandeja con no leídos, privacidad de quién puede
 * escribir, bloqueos, borrar un mensaje propio y reportarlo.
 */
@IntegrationTest
class MessagingFlowTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	LoggedIn ana;

	LoggedIn bob;

	LoggedIn carol;

	@BeforeEach
	void setUp() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		ana = auth.registerVerifyAndLogin();
		bob = auth.registerVerifyAndLogin();
		carol = auth.registerVerifyAndLogin();
	}

	@Test
	void conversationInboxAndUnread() {
		assertThat(send(ana, "POST", "/api/v1/conversations",
				"{\"username\":\"%s\",\"body\":\"Hola\"}".formatted(ana.username())))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		String conversation = JsonPath.read(body(send(ana, "POST", "/api/v1/conversations",
				"{\"username\":\"%s\",\"body\":\"¿Te queda el Catan?\"}".formatted(bob.username()))), "$.conversationId");
		// Escribir otra vez a la misma persona sigue la misma conversación
		assertThat(send(ana, "POST", "/api/v1/conversations",
				"{\"username\":\"%s\",\"body\":\"Lo busco para regalar\"}".formatted(bob.username())))
			.bodyJson()
			.extractingPath("$.conversationId")
			.isEqualTo(conversation);

		assertThat(send(bob, "GET", "/api/v1/me/inbox/unread", null)).bodyJson().extractingPath("$.count").isEqualTo(1);
		assertThat(send(bob, "GET", "/api/v1/me/inbox", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].source").isEqualTo("DIRECT");
			assertThat(json).extractingPath("$[0].other.username").isEqualTo(ana.username());
			assertThat(json).extractingPath("$[0].lastBody").isEqualTo("Lo busco para regalar");
			assertThat(json).extractingPath("$[0].unread").isEqualTo(true);
		});
		// Abrirla la marca como leída
		assertThat(send(bob, "GET", "/api/v1/conversations/" + conversation, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.messages.length()").isEqualTo(2);
			assertThat(json).extractingPath("$.messages[0].mine").isEqualTo(false);
			assertThat(json).extractingPath("$.canReply").isEqualTo(true);
		});
		assertThat(send(bob, "GET", "/api/v1/me/inbox/unread", null)).bodyJson().extractingPath("$.count").isEqualTo(0);
		String reply = JsonPath.read(body(send(bob, "POST", "/api/v1/conversations/" + conversation + "/messages",
				"{\"body\":\"Sí, aún lo tengo\"}")), "$.id");
		assertThat(send(ana, "GET", "/api/v1/me/inbox/unread", null)).bodyJson().extractingPath("$.count").isEqualTo(1);

		// Nadie de fuera la ve
		assertThat(send(carol, "GET", "/api/v1/conversations/" + conversation, null)).hasStatus(HttpStatus.NOT_FOUND);

		// Reportar un mensaje: solo quien está en la conversación, y no uno propio
		String report = "{\"targetType\":\"MESSAGE\",\"targetId\":\"%s\",\"reason\":\"ABUSE\"}".formatted(reply);
		assertThat(send(carol, "POST", "/api/v1/reports", report)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(bob, "POST", "/api/v1/reports", report)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "POST", "/api/v1/reports", report)).hasStatus(HttpStatus.CREATED);

		// Borrar uno propio
		assertThat(send(bob, "DELETE", "/api/v1/direct-messages/" + reply, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "GET", "/api/v1/conversations/" + conversation, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.messages[2].deleted").isEqualTo(true);
			assertThat(json).extractingPath("$.messages[2].body").isEqualTo("");
		});
	}

	@Test
	void privacyAndBlocks() {
		// Carol solo acepta mensajes de sus amistades
		assertThat(send(carol, "PATCH", "/api/v1/me/settings", """
				{"language":"es","theme":"SYSTEM","timezone":"Europe/Madrid","privacy":{"showCollection":true,
				 "showWishlist":true,"showLists":true,"showActivity":true,"messages":"FRIENDS"}}
				""")).hasStatusOk();
		assertThat(send(ana, "GET", "/api/v1/users/" + carol.username() + "/messaging", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.allowed").isEqualTo(false);
				assertThat(json).extractingPath("$.reason").isEqualTo("messages-friends-only");
			});
		assertThat(send(ana, "POST", "/api/v1/conversations",
				"{\"username\":\"%s\",\"body\":\"Hola\"}".formatted(carol.username())))
			.hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/messages-friends-only");

		// Con una conversación ya empezada, un bloqueo impide seguir
		String conversation = JsonPath.read(body(send(ana, "POST", "/api/v1/conversations",
				"{\"username\":\"%s\",\"body\":\"Hola Bob\"}".formatted(bob.username()))), "$.conversationId");
		assertThat(send(bob, "PUT", "/api/v1/me/blocks/" + ana.username(), null)).hasStatus2xxSuccessful();
		assertThat(send(ana, "POST", "/api/v1/conversations/" + conversation + "/messages", "{\"body\":\"¿Sigues?\"}"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(ana, "GET", "/api/v1/conversations/" + conversation, null)).bodyJson()
			.extractingPath("$.canReply")
			.isEqualTo(false);
		List<Object> bobInbox = JsonPath.read(body(send(bob, "GET", "/api/v1/me/inbox", null)), "$");
		assertThat(bobInbox).isEmpty();
	}

	/** ADR-341: se encuentra lo dicho en las conversaciones propias, sin acentos, ni lo borrado ni lo bloqueado. */
	@Test
	void searchInMessages() {
		String conversation = JsonPath.read(body(send(ana, "POST", "/api/v1/conversations",
				"{\"username\":\"%s\",\"body\":\"Llevo el Camión al 100%% el sábado\"}".formatted(bob.username()))), "$.conversationId");
		String gone = JsonPath.read(body(send(ana, "POST", "/api/v1/conversations/" + conversation + "/messages",
				"{\"body\":\"Otro camion que borro\"}")), "$.id");
		send(ana, "DELETE", "/api/v1/direct-messages/" + gone, null);

		for (LoggedIn who : List.of(ana, bob)) {
			assertThat(send(who, "GET", "/api/v1/me/inbox/search?q=CAMION", null)).bodyJson().satisfies(json -> {
				assertThat(json).extractingPath("$.length()").isEqualTo(1);
				assertThat(json).extractingPath("$[0].lastBody").isEqualTo("Llevo el Camión al 100% el sábado");
				assertThat(json).extractingPath("$[0].route").asString().startsWith("/messages/" + conversation + "?m=");
			});
		}
		assertThat(send(carol, "GET", "/api/v1/me/inbox/search?q=camion", null)).bodyJson().extractingPath("$").asArray().isEmpty();
		// Los comodines de LIKE son texto
		assertThat(send(ana, "GET", "/api/v1/me/inbox/search?q=0% el", null)).bodyJson().extractingPath("$.length()").isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/inbox/search?q=L%o", null)).bodyJson().extractingPath("$").asArray().isEmpty();
		assertThat(send(ana, "GET", "/api/v1/me/inbox/search?q=a", null)).hasStatus(HttpStatus.BAD_REQUEST);

		send(bob, "PUT", "/api/v1/me/blocks/" + ana.username(), null);
		assertThat(send(bob, "GET", "/api/v1/me/inbox/search?q=camion", null)).bodyJson().extractingPath("$").asArray().isEmpty();
	}

	/** Enviar un item, responder a un mensaje concreto y lo que se ve cuando ya no están (ADR-313). */
	@Test
	void itemsAndReplies() {
		UUID item = item("Catan de viaje");
		assertThat(send(ana, "GET", "/api/v1/users/" + bob.username() + "/messaging", null)).bodyJson()
			.extractingPath("$.other.username")
			.isEqualTo(bob.username());
		// Ni vacío ni con un item que no existe
		assertThat(send(ana, "POST", "/api/v1/conversations", "{\"username\":\"%s\",\"body\":\" \"}".formatted(bob.username())))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "POST", "/api/v1/conversations",
				"{\"username\":\"%s\",\"itemId\":\"%s\"}".formatted(bob.username(), UUID.randomUUID())))
			.hasStatus(HttpStatus.NOT_FOUND);
		String conversation = JsonPath.read(body(send(ana, "POST", "/api/v1/conversations",
				"{\"username\":\"%s\",\"itemId\":\"%s\"}".formatted(bob.username(), item))), "$.conversationId");
		// En la bandeja, un mensaje con solo un item enseña su título
		assertThat(send(bob, "GET", "/api/v1/me/inbox", null)).bodyJson()
			.extractingPath("$[0].lastBody")
			.isEqualTo("Catan de viaje");
		String uri = "/api/v1/conversations/" + conversation;
		String first = JsonPath.read(body(send(bob, "GET", uri, null)), "$.messages[0].id");
		assertThat(send(bob, "POST", uri + "/messages",
				"{\"body\":\"¡Me lo quedo!\",\"replyTo\":\"%s\"}".formatted(first)))
			.hasStatus(HttpStatus.CREATED)
			.bodyJson()
			.extractingPath("$.replyTo.text")
			.isEqualTo("Catan de viaje");
		assertThat(send(ana, "GET", uri, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.messages[0].item.title").isEqualTo("Catan de viaje");
			assertThat(json).extractingPath("$.messages[1].replyTo.id").isEqualTo(first);
			assertThat(json).extractingPath("$.messages[1].replyTo.mine").isEqualTo(true);
		});
		// No se responde a un mensaje de otra conversación
		String other = JsonPath.read(body(send(ana, "POST", "/api/v1/conversations",
				"{\"username\":\"%s\",\"body\":\"Hola\"}".formatted(carol.username()))), "$.conversationId");
		assertThat(send(ana, "POST", "/api/v1/conversations/" + other + "/messages",
				"{\"body\":\"x\",\"replyTo\":\"%s\"}".formatted(first)))
			.hasStatus(HttpStatus.NOT_FOUND);
		// Un item retirado deja de verse, y lo borrado no se cita
		jdbc.sql("UPDATE items SET status = 'REJECTED' WHERE id = :id").param("id", item).update();
		assertThat(send(bob, "GET", uri, null)).bodyJson().extractingPath("$.messages[0].itemGone").isEqualTo(true);
		assertThat(send(ana, "DELETE", "/api/v1/direct-messages/" + first, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "GET", uri, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.messages[0].itemGone").isEqualTo(false);
			assertThat(json).extractingPath("$.messages[1].replyTo.deleted").isEqualTo(true);
			assertThat(json).extractingPath("$.messages[1].replyTo.text").isEqualTo("");
		});
	}

	/** Un enlace a la app sale con su título solo para quien puede verlo; los de fuera se ignoran (ADR-315). */
	@Test
	void linkCards() {
		String slug = "cartas" + UUID.randomUUID().toString().substring(0, 8);
		UUID community = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO communities (id, slug, name, visibility, owner_id, member_count, created_at, updated_at)
				SELECT :id, :slug, 'Cartas de siempre', 'PUBLIC', id, 1, now(), now() FROM users WHERE username = :u""")
			.param("id", community)
			.param("slug", slug)
			.param("u", ana.username())
			.update();
		String listed = JsonPath.read(body(send(ana, "POST", "/api/v1/me/lists",
				"{\"name\":\"Mis joyas\",\"visibility\":\"PRIVATE\"}")), "$.id");
		UUID azul = item("Azul enlazado");
		String ask = "{\"urls\":[\"/c/%s\",\"/lists/%s\",\"/u/%s\",\"http://localhost:4200/h/juegos-de-mesa/items/%s?x=1\",\"https://example.com/c/%s\",\"/marketplace/nada\",\"//example.com/u/a\"]}"
			.formatted(slug, listed, ana.username(), azul, slug);

		String mine = body(send(ana, "POST", "/api/v1/links/cards", ask));
		assertThat(JsonPath.<List<String>>read(mine, "$[*].card.title")).contains("Cartas de siempre", "Mis joyas",
				"Azul enlazado")
			.hasSize(4);
		assertThat(JsonPath.<List<String>>read(mine, "$[*].route")).contains("/h/juegos-de-mesa/items/" + azul + "?x=1");

		// La lista es privada: a otra persona no se le dice ni cómo se llama
		String others = body(send(bob, "POST", "/api/v1/links/cards", ask));
		assertThat(JsonPath.<List<String>>read(others, "$[*].card.title")).contains("Cartas de siempre", "Azul enlazado")
			.doesNotContain("Mis joyas");
		assertThat(mvc.post()
			.uri("/api/v1/links/cards")
			.contentType(MediaType.APPLICATION_JSON)
			.content(ask)).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, 'dm-' || :id, 'USER', 'PUBLISHED'
				FROM content_types t WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).update();
		return id;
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
		request = request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
