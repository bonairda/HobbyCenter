package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;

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

/** Lo que una persona ve de otras: gustos parecidos, lo que hay en común y quién tiene un item (ADR-193). */
@IntegrationTest
class PeopleTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void peopleAreFoundByWhatTheyShare() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		List<UUID> shared = List.of(item("Común uno"), item("Común dos"));
		for (LoggedIn who : List.of(ana, bob)) {
			shared.forEach(i -> assertThat(send(who, "PUT", "/api/v1/me/items/" + i, "{\"inCollection\":true}")).hasStatusOk());
		}
		UUID secret = item("Privado");
		send(ana, "PUT", "/api/v1/me/items/" + secret, "{\"inCollection\":true}");
		send(bob, "PUT", "/api/v1/me/items/" + secret, "{\"inCollection\":true,\"visibility\":\"PRIVATE\"}");

		assertThat(send(ana, "GET", "/api/v1/me/people?hobby=gaming", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[?(@.username == '" + bob.username() + "')].shared")
				.asArray()
				.containsExactly(2);
		});
		assertThat(send(ana, "GET", "/api/v1/users/" + bob.username() + "/in-common", null)).bodyJson()
			.extractingPath("$.shared")
			.isEqualTo(2);

		// Quién tiene un item: solo de los míos, y nunca lo que marcó como privado
		assertThat(send(ana, "GET", "/api/v1/items/" + shared.getFirst() + "/friends", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(0);
		send(ana, "PUT", "/api/v1/me/following/" + bob.username(), null);
		assertThat(send(ana, "GET", "/api/v1/items/" + shared.getFirst() + "/friends", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/items/" + secret + "/friends", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(0);
		// A quien ya se sigue no hace falta descubrirlo
		assertThat(send(ana, "GET", "/api/v1/me/people?hobby=gaming", null)).bodyJson()
			.extractingPath("$[?(@.username == '" + bob.username() + "')]")
			.asArray()
			.isEmpty();
	}

	@Test
	void whereAnItemBelongsAndWhatTheTeamHasPending() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		UUID card = item("Carta con expansión " + UUID.randomUUID());
		String set = "T" + Long.toString(System.nanoTime(), 36).toUpperCase(java.util.Locale.ROOT);
		jdbc.sql("""
				UPDATE items SET content_type_id = t.id, hobby_id = t.hobby_id, attributes = CAST(:a AS jsonb)
				FROM content_types t
				WHERE items.id = :id AND t.id = CAST('01900000-0000-7000-8000-000000000902' AS uuid)
				""")
			.param("a", "{\"game\":\"pokemon\",\"setCode\":\"%s\",\"setName\":\"Expansión de prueba\"}".formatted(set))
			.param("id", card)
			.update();
		assertThat(send(admin, "GET", "/api/v1/items/" + card + "/sets", null)).hasStatusOk();
		for (String uri : List.of("/api/v1/admin/items/incomplete/by-hobby", "/api/v1/admin/items/duplicates/by-hobby")) {
			assertThat(send(admin, "GET", uri, null)).hasStatusOk();
		}
		assertThat(send(admin, "GET", "/api/v1/admin/items/incomplete/by-hobby", null)).bodyJson()
			.extractingPath("$[*].count")
			.asArray()
			.isNotEmpty();
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "val-" + id).update();
		return id;
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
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
