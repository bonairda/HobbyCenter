package com.hobbycenter.community;

import static org.assertj.core.api.Assertions.assertThat;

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

/** Votos en mensajes, solución del tema y orden de temas (ADR-079). */
@IntegrationTest
class ForumVotesTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void votesSolutionAndSorting() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn eve = auth.registerVerifyAndLogin();

		String created = body(send(ana, "POST", "/api/v1/communities",
				"{\"name\":\"Votos " + ana.username() + "\",\"visibility\":\"PUBLIC\"}"));
		String slug = JsonPath.read(created, "$.slug");
		String forum = JsonPath.read(created, "$.forums[0].id");
		send(bob, "POST", "/api/v1/communities/" + slug + "/membership", null);

		String question = JsonPath.read(body(send(ana, "POST", "/api/v1/forums/" + forum + "/topics",
				"{\"title\":\"¿Mejor barniz para miniaturas?\",\"body\":\"Busco uno mate que no amarillee.\"}")), "$.id");
		String other = JsonPath.read(body(send(ana, "POST", "/api/v1/forums/" + forum + "/topics",
				"{\"title\":\"Presentaos\",\"body\":\"Hola a todos\"}")), "$.id");
		send(bob, "POST", "/api/v1/topics/" + question + "/posts", "{\"body\":\"El de Vallejo, sin duda.\"}");

		String firstPost = JsonPath.read(body(send(ana, "GET", "/api/v1/topics/" + question, null)), "$.posts[0].id");
		String answer = JsonPath.read(body(send(ana, "GET", "/api/v1/topics/" + question, null)), "$.posts[1].id");

		// No se vota lo propio; sin ser miembro, tampoco
		assertThat(send(ana, "PUT", "/api/v1/posts/" + firstPost + "/vote", "{\"value\":1}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(eve, "PUT", "/api/v1/posts/" + firstPost + "/vote", "{\"value\":1}"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(bob, "PUT", "/api/v1/posts/" + firstPost + "/vote", "{\"value\":2}"))
			.hasStatus(HttpStatus.BAD_REQUEST);

		// Voto a favor del primer mensaje: puntúa el tema; cambiar y quitar el voto
		assertThat(send(bob, "PUT", "/api/v1/posts/" + firstPost + "/vote", "{\"value\":1}")).bodyJson()
			.extractingPath("$.score")
			.isEqualTo(1);
		assertThat(send(ana, "PUT", "/api/v1/posts/" + answer + "/vote", "{\"value\":-1}")).bodyJson()
			.extractingPath("$.score")
			.isEqualTo(-1);
		assertThat(send(ana, "PUT", "/api/v1/posts/" + answer + "/vote", "{\"value\":1}")).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.score").isEqualTo(1);
				assertThat(json).extractingPath("$.myVote").isEqualTo(1);
			});

		// Solo el autor del tema (o moderación) marca la solución, y nunca el primer mensaje
		assertThat(send(bob, "PUT", "/api/v1/topics/" + question + "/solution", "{\"postId\":\"" + answer + "\"}"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(ana, "PUT", "/api/v1/topics/" + question + "/solution", "{\"postId\":\"" + firstPost + "\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "PUT", "/api/v1/topics/" + question + "/solution", "{\"postId\":\"" + answer + "\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);

		assertThat(send(bob, "GET", "/api/v1/topics/" + question, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.score").isEqualTo(1);
			assertThat(json).extractingPath("$.solution.postId").isEqualTo(answer);
			assertThat(json).extractingPath("$.posts[0].myVote").isEqualTo(1);
			assertThat(json).extractingPath("$.posts[1].solution").isEqualTo(true);
			assertThat(json).extractingPath("$.posts[1].canVote").isEqualTo(false);
		});

		// Orden: más votados primero; «sin respuesta» solo el que no tiene respuestas
		assertThat(send(null, "GET", "/api/v1/forums/" + forum + "/topics?sort=TOP", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.topics[0].id").isEqualTo(question);
				assertThat(json).extractingPath("$.topics[0].solved").isEqualTo(true);
				assertThat(json).extractingPath("$.topics[0].excerpt").isEqualTo("Busco uno mate que no amarillee.");
			});
		assertThat(send(null, "GET", "/api/v1/forums/" + forum + "/topics?sort=UNANSWERED", null)).bodyJson()
			.extractingPath("$.topics[*].id")
			.asArray()
			.containsExactly(other);
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			default -> mvc.get().uri(uri);
		};
		if (who != null) {
			request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		}
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

}
