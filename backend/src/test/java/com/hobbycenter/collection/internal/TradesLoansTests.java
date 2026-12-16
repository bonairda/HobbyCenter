package com.hobbycenter.collection.internal;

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
 * Intercambios sugeridos y préstamos (ADR-104): solo hay sugerencia cuando el interés es mutuo y
 * nada es privado; un préstamo a alguien de la app aparece en su «Me han prestado» y el día del
 * plazo llega un aviso (una sola vez).
 */
@IntegrationTest
class TradesLoansTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	LoanService loans;

	@Test
	void suggestsOnlyMutualPublicTrades() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn carl = auth.registerVerifyAndLogin();
		UUID x = item("Quiero " + UUID.randomUUID());
		UUID y = item("Ofrezco " + UUID.randomUUID());

		send(ana, "PUT", "/api/v1/me/items/" + x, "{\"inWishlist\":true}");
		send(ana, "PUT", "/api/v1/me/items/" + y, "{\"inCollection\":true,\"forTrade\":true}");
		send(bob, "PUT", "/api/v1/me/items/" + x, "{\"inCollection\":true,\"forTrade\":true}");
		send(bob, "PUT", "/api/v1/me/items/" + y, "{\"inWishlist\":true}");
		send(carl, "PUT", "/api/v1/me/items/" + x, "{\"inCollection\":true,\"forTrade\":true}");

		assertThat(send(ana, "GET", "/api/v1/me/trades/suggestions", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.offering").isEqualTo(1);
			assertThat(json).extractingPath("$.matches.length()").isEqualTo(1);
			assertThat(json).extractingPath("$.matches[0].user.username").isEqualTo(bob.username());
			assertThat(json).extractingPath("$.matches[0].theyHave[0].id").isEqualTo(x.toString());
			assertThat(json).extractingPath("$.matches[0].theyWant[0].id").isEqualTo(y.toString());
		});

		// «Para intercambiar» solo vale con el item en la colección
		assertThat(send(carl, "PUT", "/api/v1/me/items/" + y, "{\"inWishlist\":true,\"forTrade\":true}")).bodyJson()
			.extractingPath("$.forTrade")
			.isEqualTo(false);

		// Carl ahora quiere lo que Ana ofrece: también es un intercambio posible
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", "/api/v1/me/trades/suggestions", null)),
				"$.matches[*].user.username")).containsExactlyInAnyOrder(bob.username(), carl.username());

		// Si Bob hace privada su copia, deja de salir
		send(bob, "PATCH", "/api/v1/me/items/" + x, "{\"visibility\":\"PRIVATE\"}");
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", "/api/v1/me/trades/suggestions", null)),
				"$.matches[*].user.username")).containsExactly(carl.username());
	}

	@Test
	void loansShowUpForTheBorrowerAndRemindOnce() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID game = item("Prestado " + UUID.randomUUID());
		UUID other = item("No es mío " + UUID.randomUUID());
		send(ana, "PUT", "/api/v1/me/items/" + game, "{\"inCollection\":true}");
		LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);

		assertThat(send(ana, "POST", "/api/v1/me/loans", "{\"itemId\":\"%s\",\"borrowerName\":\"Luis\"}".formatted(other)))
			.hasStatus(422);
		String loan = JsonPath.read(body(send(ana, "POST", "/api/v1/me/loans", """
				{"itemId":"%s","borrowerUsername":"%s","dueOn":"%s","remind":true,"notes":"Con las expansiones"}
				""".formatted(game, bob.username(), today))), "$.id");

		assertThat(send(bob, "GET", "/api/v1/me/loans", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.borrowed[0].id").isEqualTo(loan);
			assertThat(json).extractingPath("$.borrowed[0].owner.username").isEqualTo(ana.username());
		});
		assertThat(send(ana, "GET", "/api/v1/me/loans?itemId=" + game, null)).bodyJson()
			.extractingPath("$.lent[0].borrower.username")
			.isEqualTo(bob.username());

		assertThat(loans.remindDue(today)).isGreaterThanOrEqualTo(1);
		assertThat(loans.remindDue(today)).isZero();
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(JsonPath.<List<String>>read(
				body(send(ana, "GET", "/api/v1/me/notifications", null)), "$.content[*].type")).contains("LOAN_DUE"));

		// Bob lo devuelve; Ana ya no lo tiene fuera
		assertThat(send(bob, "POST", "/api/v1/me/loans/" + loan + "/return", null)).bodyJson()
			.extractingPath("$.returnedOn")
			.isEqualTo(today.toString());
		assertThat(send(bob, "GET", "/api/v1/me/loans", null)).bodyJson()
			.extractingPath("$.borrowed.length()")
			.isEqualTo(0);
		assertThat(send(bob, "DELETE", "/api/v1/me/loans/" + UUID.randomUUID(), null)).hasStatus(404);
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "tl-" + id).update();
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
