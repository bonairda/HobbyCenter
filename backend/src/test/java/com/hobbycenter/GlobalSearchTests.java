package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/** Búsqueda global agrupada por tipo y respetando lo que cada uno puede ver (ADR-081). */
@IntegrationTest
class GlobalSearchTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void findsEverythingVisibleGroupedByType() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		String word = "zq" + Long.toString(System.nanoTime(), 36);
		LoggedIn ana = auth.registerVerifyAndLogin(word + "ana", word + "ana@example.com");
		LoggedIn bob = auth.registerVerifyAndLogin();

		UUID item = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", item).param("title", "Saga " + word).param("slug", "g-" + item).update();
		send(ana, HttpMethod.POST, "/api/v1/shops", "{\"name\":\"Tienda " + word + "\"}");
		String open = JsonPath.read(AuthTestSupport.contentOf(send(ana, HttpMethod.POST, "/api/v1/communities",
				"{\"name\":\"Club " + word + "\",\"visibility\":\"PUBLIC\"}").getResponse()), "$.forums[0].id");
		send(ana, HttpMethod.POST, "/api/v1/forums/" + open + "/topics",
				"{\"title\":\"Hilo " + word + "\",\"body\":\"Hola\"}");
		String hidden = JsonPath.read(AuthTestSupport.contentOf(send(ana, HttpMethod.POST, "/api/v1/communities",
				"{\"name\":\"Secreto " + word + "\",\"visibility\":\"PRIVATE\"}").getResponse()), "$.forums[0].id");
		send(ana, HttpMethod.POST, "/api/v1/forums/" + hidden + "/topics",
				"{\"title\":\"Oculto " + word + "\",\"body\":\"Shh\"}");

		// Sin sesión: todo lo público, agrupado y en orden
		assertThat(mvc.get().uri("/api/v1/search?q=" + word).exchange()).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.groups[*].type")
				.asArray()
				.containsExactly("ITEM", "PERSON", "SHOP", "COMMUNITY", "TOPIC");
			assertThat(json).extractingPath("$.groups[0].hits[0].route").isEqualTo("/h/gaming/items/" + item);
			assertThat(json).extractingPath("$.groups[?(@.type == 'COMMUNITY')].hits[*].title")
				.asArray()
				.containsExactly("Club " + word);
			assertThat(json).extractingPath("$.groups[?(@.type == 'TOPIC')].hits[*].title")
				.asArray()
				.containsExactly("Hilo " + word);
		});

		// Por hobby (ADR-192): en cuáles hay algo, y solo los items del elegido
		assertThat(mvc.get().uri("/api/v1/items/search-hobbies?q=" + word).exchange()).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[*].hobby").asArray().containsExactly("gaming");
			assertThat(json).extractingPath("$[0].count").isEqualTo(1);
		});
		jdbc.sql("UPDATE hobbies SET status = 'ACTIVE' WHERE slug = 'books'").update();
		assertThat(mvc.get().uri("/api/v1/search?q=" + word + "&hobby=books").exchange()).bodyJson()
			.extractingPath("$.groups[*].type")
			.asArray()
			.containsExactly("PERSON", "SHOP", "COMMUNITY", "TOPIC");

		// La autora de la comunidad privada sí ve su tema; otra persona, no
		assertThat(send(ana, HttpMethod.GET, "/api/v1/search?q=" + word + "&types=TOPIC", null)).bodyJson()
			.extractingPath("$.groups[0].hits[*].title")
			.asArray()
			.containsExactlyInAnyOrder("Hilo " + word, "Oculto " + word);
		assertThat(send(bob, HttpMethod.GET, "/api/v1/search?q=" + word + "&types=TOPIC", null)).bodyJson()
			.extractingPath("$.groups[0].hits[*].title")
			.asArray()
			.containsExactly("Hilo " + word);

		// Perfil privado: fuera de los resultados
		jdbc.sql("UPDATE profiles SET visibility = 'PRIVATE' WHERE user_id = (SELECT id FROM users WHERE username = :u)")
			.param("u", ana.username())
			.update();
		assertThat(mvc.get().uri("/api/v1/search?q=" + word + "&types=PERSON").exchange()).bodyJson()
			.extractingPath("$.groups")
			.asArray()
			.isEmpty();
		// Menos de 2 caracteres: nada
		assertThat(mvc.get().uri("/api/v1/search?q=z").exchange()).bodyJson()
			.extractingPath("$.groups")
			.asArray()
			.isEmpty();
	}

	@Test
	void popularItemsForOnboarding() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID hit = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, 'Popular', :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", hit).param("slug", "pop-" + hit).update();
		// Lo coleccionan muchas personas: sale el primero
		for (int i = 0; i < 3; i++) {
			LoggedIn fan = auth.registerVerifyAndLogin();
			send(fan, HttpMethod.PUT, "/api/v1/me/items/" + hit, "{\"inCollection\":true}");
		}
		send(ana, HttpMethod.PUT, "/api/v1/me/items/" + hit, "{\"inWishlist\":true}");
		assertThat(mvc.get().uri("/api/v1/items/popular?hobby=gaming&limit=5").exchange()).bodyJson()
			.extractingPath("$[0].id")
			.isEqualTo(hit.toString());
		assertThat(send(bob, HttpMethod.GET, "/api/v1/items/popular?hobby=gaming", null)).bodyJson()
			.extractingPath("$[*].id")
			.asArray()
			.contains(hit.toString());
		// Quien ya lo tiene no lo ve
		assertThat(send(ana, HttpMethod.GET, "/api/v1/items/popular?hobby=gaming", null)).bodyJson()
			.extractingPath("$[*].id")
			.asArray()
			.doesNotContain(hit.toString());
	}

	private MvcTestResult send(LoggedIn who, HttpMethod method, String uri, String json) {
		var request = mvc.method(method).uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
