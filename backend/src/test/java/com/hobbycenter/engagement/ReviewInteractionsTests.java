package com.hobbycenter.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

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

/** Reseñas: votos «útil» (no la propia), orden por útiles y respuestas con aviso y borrado. */
@IntegrationTest
class ReviewInteractionsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void votesAndReplies() throws InterruptedException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn carol = auth.registerVerifyAndLogin();
		UUID item = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				VALUES (:id, '01900000-0000-7000-8000-000000000701', '01900000-0000-7000-8000-000000000702', 1,
				        'Reseñable', :slug, 'ADMIN', 'PUBLISHED')
				""").param("id", item).param("slug", "r-" + item).update();
		String anaReview = JsonPath.read(body(send(ana, "PUT", "/api/v1/items/" + item + "/reviews/me", "{\"rating\":8,\"body\":\"Muy bueno\"}")), "$.id");
		String carolReview = JsonPath.read(body(send(carol, "PUT", "/api/v1/items/" + item + "/reviews/me", "{\"rating\":6}")), "$.id");

		// Votos: no a la propia; idempotente; se puede quitar
		assertThat(send(ana, "PUT", "/api/v1/reviews/" + anaReview + "/vote", null)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		send(bob, "PUT", "/api/v1/reviews/" + anaReview + "/vote", null);
		assertThat(send(bob, "PUT", "/api/v1/reviews/" + anaReview + "/vote", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.helpfulCount").isEqualTo(1);
			assertThat(json).extractingPath("$.votedByMe").isEqualTo(true);
		});
		send(carol, "PUT", "/api/v1/reviews/" + anaReview + "/vote", null);
		assertThat(send(null, "GET", "/api/v1/items/" + item + "/reviews?sort=helpful", null)).bodyJson()
			.extractingPath("$.content[*].id")
			.asArray()
			.containsExactly(anaReview, carolReview);
		assertThat(send(carol, "DELETE", "/api/v1/reviews/" + anaReview + "/vote", null)).bodyJson()
			.extractingPath("$.helpfulCount")
			.isEqualTo(1);

		// Respuestas: aviso al autor; la borra su autor, el de la reseña o moderación
		assertThat(send(bob, "POST", "/api/v1/reviews/" + anaReview + "/replies", "{\"body\":\" \"}")).hasStatus(HttpStatus.BAD_REQUEST);
		String reply = JsonPath.read(body(send(bob, "POST", "/api/v1/reviews/" + anaReview + "/replies", "{\"body\":\"¡Totalmente de acuerdo!\"}")), "$.id");
		assertThat(send(null, "GET", "/api/v1/reviews/" + anaReview + "/replies", null)).bodyJson()
			.extractingPath("$[0].body")
			.isEqualTo("¡Totalmente de acuerdo!");
		assertThat(send(null, "GET", "/api/v1/items/" + item + "/reviews?sort=helpful", null)).bodyJson()
			.extractingPath("$.content[0].replyCount")
			.isEqualTo(1);
		await(ana, b -> JsonPath.<List<String>>read(b, "$.content[*].type").contains("REVIEW_REPLY"));
		assertThat(send(carol, "DELETE", "/api/v1/review-replies/" + reply, null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(ana, "DELETE", "/api/v1/review-replies/" + reply, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(JsonPath.<List<Object>>read(body(send(null, "GET", "/api/v1/reviews/" + anaReview + "/replies", null)), "$"))
			.isEmpty();
	}

	private void await(LoggedIn who, java.util.function.Predicate<String> condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (true) {
			String b = body(send(who, "GET", "/api/v1/me/notifications", null));
			if (condition.test(b)) {
				return;
			}
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Notification not received: " + b);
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
			case "DELETE" -> mvc.delete().uri(uri);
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

}
