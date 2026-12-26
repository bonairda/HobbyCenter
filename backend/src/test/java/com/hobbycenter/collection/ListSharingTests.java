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

	/** ADR-330: listas públicas de otras personas sobre un hobby. */
	@Test
	void publicListsOfOthersAreFoundInTheirHobby() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn eva = auth.registerVerifyAndLogin();
		UUID game = item("Descubierto");
		String open = list(ana, "{\"name\":\"Imprescindibles\",\"visibility\":\"PUBLIC\"}");
		String hidden = list(ana, "{\"name\":\"Solo mía\",\"visibility\":\"PRIVATE\"}");
		String empty = list(ana, "{\"name\":\"Vacía\",\"visibility\":\"PUBLIC\"}");
		for (String l : List.of(open, hidden)) {
			assertThat(send(ana, "PUT", "/api/v1/me/lists/" + l + "/items/" + game, "{}")).hasStatus(204);
		}
		assertThat(send(eva, "PUT", "/api/v1/lists/" + open + "/save", null)).hasStatus2xxSuccessful();

		String here = "/api/v1/me/discover-lists?size=48&hobby=gaming";
		String found = body(send(bob, "GET", here, null));
		assertThat(JsonPath.<List<String>>read(found, "$.content[*].id")).contains(open).doesNotContain(hidden, empty);
		String mine = "$.content[?(@.id == '" + open + "')]";
		assertThat(JsonPath.<List<Integer>>read(found, mine + ".saves")).containsExactly(1);
		assertThat(JsonPath.<List<Boolean>>read(found, mine + ".saved")).containsExactly(false);
		assertThat(JsonPath.<List<String>>read(found, mine + ".ownerUsername")).containsExactly(ana.username());
		assertThat(JsonPath.<List<Boolean>>read(body(send(eva, "GET", here, null)), mine + ".saved")).containsExactly(true);

		// Ni en otro hobby, ni las propias, ni con un bloqueo de por medio
		assertThat(ids(bob, "/api/v1/me/discover-lists?size=48&hobby=books")).doesNotContain(open);
		assertThat(ids(ana, here)).doesNotContain(open);
		send(ana, "PUT", "/api/v1/me/blocks/" + bob.username(), null);
		assertThat(ids(bob, here)).doesNotContain(open);
	}

	private List<String> ids(LoggedIn who, String uri) {
		return JsonPath.read(body(send(who, "GET", uri, null)), "$.content[*].id");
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

	/**
	 * ADR-160: el enlace de una lista pública se abre aunque el perfil sea privado, se puede guardar en
	 * Mis listas, y las públicas de la gente que sigues salen solas.
	 */
	@Test
	void aPublicListOpensFromItsLinkAndCanBeSaved() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID one = item("Uno");
		String list = list(ana, "{\"name\":\"Para ver\"}");
		send(ana, "PUT", "/api/v1/me/lists/" + list + "/items/" + one, "{}");
		String secret = list(ana, "{\"name\":\"Mía\",\"visibility\":\"PRIVATE\"}");
		send(ana, "PUT", "/api/v1/me/lists/" + secret + "/items/" + one, "{}");
		jdbc.sql("UPDATE profiles SET visibility = 'PRIVATE' WHERE user_id = (SELECT id FROM users WHERE email = :e)")
			.param("e", ana.email())
			.update();

		// El perfil privado no cierra el enlace de la pública; la privada sigue cerrada
		assertThat(send(bob, "GET", "/api/v1/lists/" + list, null)).hasStatus(200)
			.bodyJson()
			.extractingPath("$.saved")
			.isEqualTo(false);
		assertThat(send(bob, "GET", "/api/v1/lists/" + secret, null)).hasStatus(404);
		assertThat(mvc.get().uri("/api/v1/lists/" + list)).hasStatus(404);

		// Guardarla: sale en Mis listas con quién es, y no da permiso para editarla
		assertThat(send(bob, "PUT", "/api/v1/lists/" + list + "/save", null)).hasStatus(204);
		assertThat(send(bob, "PUT", "/api/v1/lists/" + list + "/save", null)).hasStatus(204);
		assertThat(send(bob, "PUT", "/api/v1/lists/" + secret + "/save", null)).hasStatus(404);
		assertThat(send(ana, "PUT", "/api/v1/lists/" + list + "/save", null)).hasStatus(422);
		assertThat(send(bob, "GET", "/api/v1/me/saved-lists", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.length()").isEqualTo(1);
			assertThat(json).extractingPath("$[0].ownerUsername").isEqualTo(ana.username());
			assertThat(json).extractingPath("$[0].canEdit").isEqualTo(false);
		});
		assertThat(send(bob, "GET", "/api/v1/lists/" + list, null)).bodyJson().extractingPath("$.saved").isEqualTo(true);
		assertThat(send(bob, "PUT", "/api/v1/me/lists/" + list + "/items/" + item("Dos"), "{}")).hasStatus(404);

		// Si pasa a privada, deja de salir
		send(ana, "PATCH", "/api/v1/me/lists/" + list, "{\"name\":\"Para ver\",\"visibility\":\"PRIVATE\"}");
		assertThat(send(bob, "GET", "/api/v1/me/saved-lists", null)).bodyJson().extractingPath("$.length()").isEqualTo(0);
		send(ana, "PATCH", "/api/v1/me/lists/" + list, "{\"name\":\"Para ver\",\"visibility\":\"PUBLIC\"}");
		assertThat(send(bob, "DELETE", "/api/v1/lists/" + list + "/save", null)).hasStatus(204);
		assertThat(send(bob, "GET", "/api/v1/me/saved-lists", null)).bodyJson().extractingPath("$.length()").isEqualTo(0);

		// De gente que sigues: solo las públicas con algo dentro, y si el perfil las enseña
		assertThat(send(bob, "GET", "/api/v1/me/following-lists", null)).bodyJson().extractingPath("$.length()").isEqualTo(0);
		jdbc.sql("UPDATE profiles SET visibility = 'PUBLIC' WHERE user_id = (SELECT id FROM users WHERE email = :e)")
			.param("e", ana.email())
			.update();
		send(bob, "PUT", "/api/v1/me/following/" + ana.username(), null);
		list(ana, "{\"name\":\"Vacía\"}");
		assertThat(send(bob, "GET", "/api/v1/me/following-lists", null)).bodyJson()
			.extractingPath("$[*].id")
			.isEqualTo(List.of(list));
	}

	/** ADR-146: crear una lista a partir de otras y volcar una entera en otra. */
	@Test
	void listsAreMadeFromOtherLists() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID one = item("Uno");
		UUID two = item("Dos");
		UUID three = item("Tres");
		String publicList = list(ana, "{\"name\":\"Pública\"}");
		send(ana, "PUT", "/api/v1/me/lists/" + publicList + "/items/" + two, "{\"note\":\"de las buenas\"}");
		send(ana, "PUT", "/api/v1/me/lists/" + publicList + "/items/" + one, "{}");
		String secret = list(ana, "{\"name\":\"Secreta\",\"visibility\":\"PRIVATE\"}");
		send(ana, "PUT", "/api/v1/me/lists/" + secret + "/items/" + three, "{\"note\":\"solo para mí\"}");
		String mine = list(bob, "{\"name\":\"De Bob\"}");
		send(bob, "PUT", "/api/v1/me/lists/" + mine + "/items/" + one, "{}");

		// Nueva con lo de dos listas, en orden y sin repetir
		MvcTestResult created = send(bob, "POST", "/api/v1/me/lists?from=" + mine + "&from=" + publicList,
				"{\"name\":\"Todo\"}");
		assertThat(created).hasStatus(201).bodyJson().extractingPath("$.itemCount").isEqualTo(2);
		assertThat(items(bob, JsonPath.read(body(created), "$.id"))).isEqualTo(List.of(one.toString(), two.toString()));

		// Volcar en una que ya existe: se salta lo que ya estaba, y repetir no añade nada
		String from = "/api/v1/me/lists/" + mine + "/from/" + publicList;
		assertThat(send(bob, "POST", from, null)).hasStatus(200).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.added").isEqualTo(1);
			assertThat(json).extractingPath("$.skipped").isEqualTo(1);
		});
		assertThat(send(bob, "POST", from, null)).bodyJson().extractingPath("$.added").isEqualTo(0);
		assertThat(items(bob, mine)).isEqualTo(List.of(one.toString(), two.toString()));

		// Ni desde una que no puede ver (y no queda la lista a medias) ni en una que no es suya
		assertThat(send(bob, "POST", "/api/v1/me/lists/" + mine + "/from/" + secret, null)).hasStatus(404);
		assertThat(send(bob, "POST", "/api/v1/me/lists?from=" + secret, "{\"name\":\"No\"}")).hasStatus(404);
		assertThat(send(bob, "GET", "/api/v1/me/lists", null)).bodyJson().extractingPath("$.length()").isEqualTo(2);
		assertThat(send(bob, "POST", "/api/v1/me/lists/" + publicList + "/from/" + mine, null)).hasStatus(404);
		assertThat(send(ana, "POST", "/api/v1/me/lists/" + publicList + "/from/" + publicList, null)).hasStatus(400);

		// Las notas de una privada no salen en una pública
		send(ana, "POST", "/api/v1/me/lists/" + publicList + "/from/" + secret, null);
		assertThat(items(ana, publicList)).hasSize(3);
		assertThat(body(send(bob, "GET", "/api/v1/lists/" + publicList, null))).contains("de las buenas")
			.doesNotContain("solo para mí");
	}

	private List<String> items(LoggedIn who, String list) {
		return JsonPath.read(body(send(who, "GET", "/api/v1/lists/" + list, null)), "$.items[*].item.id");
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
