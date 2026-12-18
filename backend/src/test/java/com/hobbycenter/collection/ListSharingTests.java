package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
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

/** Compartir listas con personas concretas y guardarse una copia (ADR-141). */
@IntegrationTest
class ListSharingTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void shareAPrivateListToSeeAndToEdit() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn eva = auth.registerVerifyAndLogin();
		UUID one = item("Uno");
		UUID two = item("Dos");
		String list = list(ana, "{\"name\":\"Para jugar juntos\",\"visibility\":\"PRIVATE\"}");
		send(ana, "PUT", "/api/v1/me/lists/" + list + "/items/" + one, "{}");
		String person = "/api/v1/me/lists/" + list + "/people/" + bob.username();

		// Privada: nadie más la ve, y solo su dueña la comparte
		assertThat(send(bob, "GET", "/api/v1/lists/" + list, null)).hasStatus(404);
		assertThat(send(bob, "PUT", person, "{\"canEdit\":true}")).hasStatus(404);
		assertThat(send(bob, "GET", "/api/v1/me/lists/" + list + "/people", null)).hasStatus(404);
		assertThat(send(ana, "PUT", "/api/v1/me/lists/" + list + "/people/" + ana.username(), "{\"canEdit\":true}"))
			.hasStatus(422);

		// Solo ver
		assertThat(send(ana, "PUT", person, "{\"canEdit\":false}")).bodyJson()
			.extractingPath("$[*].username")
			.isEqualTo(List.of(bob.username()));
		assertThat(send(bob, "GET", "/api/v1/lists/" + list, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.mine").isEqualTo(false);
			assertThat(json).extractingPath("$.shared").isEqualTo(true);
			assertThat(json).extractingPath("$.canEdit").isEqualTo(false);
		});
		assertThat(send(bob, "PUT", "/api/v1/me/lists/" + list + "/items/" + two, "{}")).hasStatus(404);
		assertThat(send(bob, "GET", "/api/v1/me/shared-lists?itemId=" + one, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.length()").isEqualTo(1);
			assertThat(json).extractingPath("$[0].ownerUsername").isEqualTo(ana.username());
			assertThat(json).extractingPath("$[0].containsItem").isEqualTo(true);
			assertThat(json).extractingPath("$[0].canEdit").isEqualTo(false);
		});
		assertThat(send(eva, "GET", "/api/v1/lists/" + list, null)).hasStatus(404);
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(types(bob)).containsOnlyOnce("LIST_SHARED"));

		// También editar (sin otro aviso), pero no cambiarla ni borrarla
		send(ana, "PUT", person, "{\"canEdit\":true}");
		assertThat(send(bob, "PUT", "/api/v1/me/lists/" + list + "/items/" + two, "{}")).hasStatus(204);
		assertThat(send(bob, "DELETE", "/api/v1/me/lists/" + list + "/items/" + one, null)).hasStatus(204);
		assertThat(send(bob, "PATCH", "/api/v1/me/lists/" + list, "{\"name\":\"Mía\"}")).hasStatus(404);
		assertThat(send(bob, "DELETE", "/api/v1/me/lists/" + list, null)).hasStatus(404);
		assertThat(send(ana, "GET", "/api/v1/lists/" + list, null)).bodyJson()
			.extractingPath("$.items[*].item.id")
			.isEqualTo(List.of(two.toString()));
		assertThat(send(ana, "GET", "/api/v1/me/lists", null)).bodyJson().extractingPath("$[0].sharedWith").isEqualTo(1);
		assertThat(types(bob)).containsOnlyOnce("LIST_SHARED");

		// Un bloqueo lo corta mientras dure; al quitarla, se acaba
		send(ana, "PUT", "/api/v1/me/blocks/" + bob.username(), null);
		assertThat(send(bob, "GET", "/api/v1/lists/" + list, null)).hasStatus(404);
		assertThat(send(bob, "GET", "/api/v1/me/shared-lists", null)).bodyJson().extractingPath("$.length()").isEqualTo(0);
		send(ana, "DELETE", "/api/v1/me/blocks/" + bob.username(), null);
		assertThat(send(bob, "GET", "/api/v1/lists/" + list, null)).hasStatus(200);
		assertThat(send(bob, "DELETE", "/api/v1/me/shared-lists/" + list, null)).hasStatus(204);
		assertThat(send(bob, "GET", "/api/v1/lists/" + list, null)).hasStatus(404);
		assertThat(send(ana, "GET", "/api/v1/me/lists/" + list + "/people", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(0);
	}

	@Test
	void whoTakesNoMessagesTakesNoLists() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String list = list(ana, "{\"name\":\"Hola\"}");
		jdbc.sql("UPDATE user_settings SET privacy = privacy || '{\"messages\":\"NOBODY\"}' WHERE user_id = (SELECT id FROM users WHERE email = :e)")
			.param("e", bob.email())
			.update();
		MvcTestResult r = send(ana, "PUT", "/api/v1/me/lists/" + list + "/people/" + bob.username(), "{\"canEdit\":false}");
		assertThat(r).hasStatus(403);
		assertThat(body(r)).contains("share-not-allowed");
	}

	@Test
	void aSharedSetOpensAsASetAndCanBeCopied() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID one = item("Uno");
		UUID two = item("Dos");
		String list = list(ana, "{\"name\":\"Mi set\",\"visibility\":\"PRIVATE\",\"hobby\":\"gaming\",\"set\":true}");
		send(ana, "PUT", "/api/v1/me/lists/" + list + "/items/" + two, "{}");
		send(ana, "PUT", "/api/v1/me/lists/" + list + "/items/" + one, "{}");
		assertThat(send(bob, "GET", "/api/v1/hobbies/gaming/sets/list:" + list, null)).hasStatus(404);
		assertThat(send(bob, "POST", "/api/v1/lists/" + list + "/copy", null)).hasStatus(404);
		send(ana, "PUT", "/api/v1/me/lists/" + list + "/people/" + bob.username(), "{\"canEdit\":false}");
		assertThat(send(bob, "GET", "/api/v1/hobbies/gaming/sets/list:" + list, null)).hasStatus(200);

		MvcTestResult copied = send(bob, "POST", "/api/v1/lists/" + list + "/copy", null);
		assertThat(copied).hasStatus(201).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.visibility").isEqualTo("PRIVATE");
			assertThat(json).extractingPath("$.set").isEqualTo(true);
			assertThat(json).extractingPath("$.itemCount").isEqualTo(2);
		});
		// La copia es suya y no cambia la de Ana
		String copy = JsonPath.read(body(copied), "$.id");
		send(bob, "DELETE", "/api/v1/me/lists/" + copy + "/items/" + two, null);
		assertThat(send(bob, "GET", "/api/v1/lists/" + copy, null)).bodyJson()
			.extractingPath("$.items[*].item.id")
			.isEqualTo(List.of(one.toString()));
		assertThat(send(ana, "GET", "/api/v1/lists/" + list, null)).bodyJson()
			.extractingPath("$.items[*].item.id")
			.isEqualTo(List.of(two.toString(), one.toString()));
	}

	private String list(LoggedIn who, String json) {
		return JsonPath.read(body(send(who, "POST", "/api/v1/me/lists", json)), "$.id");
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "ser-" + id).update();
		return id;
	}

	private List<String> types(LoggedIn who) {
		return JsonPath.read(body(send(who, "GET", "/api/v1/me/notifications", null)), "$.content[*].type");
	}

	private static String body(MvcTestResult r) {
		try {
			return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (java.io.UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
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
		request = request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
