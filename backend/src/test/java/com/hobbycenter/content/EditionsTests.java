package com.hobbycenter.content;

import static org.assertj.core.api.Assertions.assertThat;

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

/** Ediciones y variantes (ADR-099): crearlas, elegirlas en la colección y en una tienda. */
@IntegrationTest
class EditionsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void editionsInCatalogCollectionAndShops() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID item = item("Juego con ediciones " + UUID.randomUUID());
		UUID other = item("Otro juego " + UUID.randomUUID());

		String first = JsonPath.read(body(send(ana, "POST", "/api/v1/items/" + item + "/editions",
				"{\"label\":\"Primera edición\",\"year\":2008,\"language\":\"es\",\"format\":\"Caja\"}")), "$.id");
		assertThat(send(ana, "POST", "/api/v1/items/" + item + "/editions", "{\"label\":\"primera EDICIÓN\"}"))
			.hasStatus(HttpStatus.CONFLICT);
		String foil = JsonPath.read(body(send(bob, "POST", "/api/v1/items/" + item + "/editions",
				"{\"label\":\"Foil\",\"finish\":\"foil\",\"code\":\"978-84-123\"}")), "$.id");
		assertThat(send(null, "GET", "/api/v1/items/" + item + "/editions", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.length()").isEqualTo(2);
			assertThat(json).extractingPath("$[0].label").isEqualTo("Primera edición");
			assertThat(json).extractingPath("$[1].code").isEqualTo("97884123");
		});
		// Solo quien la creó (o el equipo del catálogo) la cambia
		assertThat(send(bob, "PUT", "/api/v1/editions/" + first, "{\"label\":\"Mía\"}")).hasStatus(HttpStatus.FORBIDDEN);

		// En la colección: la copia dice qué edición es
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + item,
				"{\"inCollection\":true,\"editionId\":\"%s\"}".formatted(first))).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.editionId").isEqualTo(first);
			assertThat(json).extractingPath("$.editionLabel").isEqualTo("Primera edición");
		});
		assertThat(send(ana, "PATCH", "/api/v1/me/items/" + item, "{\"quantity\":2}")).bodyJson()
			.extractingPath("$.editionId")
			.isEqualTo(first);
		assertThat(send(ana, "PATCH", "/api/v1/me/items/" + other,
				"{\"inCollection\":true,\"editionId\":\"%s\"}".formatted(first))).hasStatus(HttpStatus.BAD_REQUEST);

		// En una tienda: el producto dice qué edición vende
		String shop = JsonPath.read(body(send(bob, "POST", "/api/v1/shops", "{\"name\":\"Tienda ediciones\"}")), "$.id");
		assertThat(send(bob, "POST", "/api/v1/shops/" + shop + "/products",
				"{\"itemId\":\"%s\",\"priceCents\":3000,\"stock\":1,\"editionId\":\"%s\"}".formatted(item, foil)))
			.hasStatus(HttpStatus.CREATED)
			.bodyJson()
			.extractingPath("$.editionLabel")
			.isEqualTo("Foil");

		// Borrar la propia
		assertThat(send(bob, "DELETE", "/api/v1/editions/" + foil, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(null, "GET", "/api/v1/items/" + item + "/editions", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(1);

		// Al fusionar el item con otro, sus ediciones pasan al que queda (y la copia conserva la suya)
		LoggedIn admin = auth.admin(jdbc);
		assertThat(send(admin, "POST", "/api/v1/admin/items/" + item + "/merge",
				"{\"targetId\":\"%s\"}".formatted(other))).hasStatusOk();
		assertThat(send(null, "GET", "/api/v1/items/" + other + "/editions", null)).bodyJson()
			.extractingPath("$[0].label")
			.isEqualTo("Primera edición");
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "ed-" + id).update();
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
		if (who != null) {
			request = request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		}
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
