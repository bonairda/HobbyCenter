package com.hobbycenter.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
