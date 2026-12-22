package com.hobbycenter.content;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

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

/** Catálogo: facetas, orden por nota (copiada desde las reseñas) y reindexado al publicar un schema. */
@IntegrationTest
class CatalogExtrasTests {

	private static final String GAME_TYPE = "01900000-0000-7000-8000-000000000702";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	/** Cuándo salió (ADR-242): por días y, si el periodo son años enteros, también lo que solo tiene año. */
	@Test
	void filtersByWhenItCameOut() {
		String suffix = Long.toString(System.nanoTime(), 36);
		UUID june = game("Junio " + suffix, "[\"PC\"]");
		UUID december = game("Diciembre " + suffix, "[\"PC\"]");
		UUID yearOnly = game("Solo Año " + suffix, "[\"PC\"]");
		game("Sin Fecha " + suffix, "[\"PC\"]");
		jdbc.sql("UPDATE items SET release_date = '2024-06-30' WHERE id = :id").param("id", june).update();
		jdbc.sql("UPDATE items SET release_date = '2024-12-31' WHERE id = :id").param("id", december).update();
		jdbc.sql("UPDATE items SET attributes = attributes || '{\"year\": \"2024\"}' WHERE id = :id").param("id", yearOnly).update();
		String search = "/api/v1/items?hobby=gaming&sort=title&q=" + suffix;
		assertThat(titles(search + "&releasedFrom=2024-01-01&releasedTo=2024-12-31"))
			.containsExactly("Diciembre " + suffix, "Junio " + suffix, "Solo Año " + suffix);
		assertThat(titles(search + "&releasedFrom=2024-06-01&releasedTo=2024-06-30")).containsExactly("Junio " + suffix);
		assertThat(titles(search + "&releasedFrom=2025-01-01")).isEmpty();
		assertThat(send(null, "GET", search + "&releasedFrom=ayer", null)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(null, "GET", "/api/v1/items/facets?hobby=gaming&type=GAME&q=" + suffix
				+ "&releasedFrom=2024-06-01&releasedTo=2024-06-30", null))
			.bodyJson()
			.extractingPath("$[?(@.key == 'platforms')].values[?(@.value == 'PC')].count")
			.asArray()
			.containsExactly(1);
	}

	@Test
	void facetsRatingSortAndReindex() throws InterruptedException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		String suffix = Long.toString(System.nanoTime(), 36);
		UUID good = game("Facetado Bueno " + suffix, "[\"PC\", \"LINUX\"]");
		UUID bad = game("Facetado Malo " + suffix, "[\"PC\"]");
		game("Facetado Sin Nota " + suffix, "[\"MAC\"]");

		// Facetas: recuento por plataforma; el filtro de un atributo no oculta sus otras opciones
		String facets = "/api/v1/items/facets?hobby=gaming&type=GAME&q=" + suffix;
		assertThat(send(null, "GET", facets, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[?(@.key == 'platforms')].values[?(@.value == 'PC')].count").asArray().containsExactly(2);
			assertThat(json).extractingPath("$[?(@.key == 'platforms')].values[?(@.value == 'MAC')].count").asArray().containsExactly(1);
		});
		assertThat(send(null, "GET", facets + "&attr=platforms:MAC", null)).bodyJson()
			.extractingPath("$[?(@.key == 'platforms')].values[?(@.value == 'PC')].count")
			.asArray()
			.containsExactly(2);
		// De las cifras, entre qué valores están (ADR-231)
		jdbc.sql("UPDATE items SET attributes = attributes || '{\"rating\": 80}' WHERE id = :id").param("id", good).update();
		jdbc.sql("UPDATE items SET attributes = attributes || '{\"rating\": 35}' WHERE id = :id").param("id", bad).update();
		assertThat(send(null, "GET", facets + "&keys=rating", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[*].key").asArray().containsExactly("rating");
			assertThat(json).extractingPath("$[0].min").isEqualTo(35);
			assertThat(json).extractingPath("$[0].max").isEqualTo(80);
		});
		assertThat(send(null, "GET", "/api/v1/items/facets?hobby=gaming", null)).hasStatus(HttpStatus.BAD_REQUEST);

		// Orden por nota: la copia en Content sigue a las reseñas (alta, edición y borrado)
		review(ana, good, 9);
		review(admin, good, 7);
		review(ana, bad, 3);
		String byRating = "/api/v1/items?hobby=gaming&type=GAME&q=" + suffix + "&sort=rating,desc";
		assertThat(titles(byRating)).containsExactly("Facetado Bueno " + suffix, "Facetado Malo " + suffix,
				"Facetado Sin Nota " + suffix);
		assertThat(jdbc.sql("SELECT rating_avg::text || '/' || rating_count FROM items WHERE id = :id").param("id", good)
			.query(String.class)
			.single()).isEqualTo("8.00/2");
		assertThat(send(ana, "PUT", "/api/v1/items/" + bad + "/reviews/me", "{\"rating\":10}")).hasStatusOk();
		assertThat(titles(byRating).getFirst()).isEqualTo("Facetado Malo " + suffix);
		assertThat(send(ana, "DELETE", "/api/v1/items/" + bad + "/reviews/me", null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(titles(byRating).getLast()).isIn("Facetado Malo " + suffix, "Facetado Sin Nota " + suffix);
		assertThat(jdbc.sql("SELECT rating_count FROM items WHERE id = :id").param("id", bad).query(Integer.class).single())
			.isZero();

		// Reindexado: un item sin índice aparece al buscar por su plataforma tras publicar el schema
		String search = "/api/v1/items?hobby=gaming&type=GAME&q=linux&size=100";
		assertThat(ids(search)).doesNotContain(good.toString());
		String draft = JsonPath.read(body(send(admin, "POST", "/api/v1/admin/content-types/" + GAME_TYPE + "/schemas", null)),
				"$.id");
		assertThat(send(admin, "POST", "/api/v1/admin/schemas/" + draft + "/publish", null)).hasStatusOk();
		await(() -> ids(search).contains(good.toString()));
	}

	private UUID game(String title, String platforms) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes)
				VALUES (:id, '01900000-0000-7000-8000-000000000701', CAST(:type AS uuid), 1, :title, :slug, 'ADMIN', 'PUBLISHED',
				        jsonb_build_object('platforms', CAST(:platforms AS jsonb)))
				""").param("id", id).param("type", GAME_TYPE).param("title", title).param("slug", "f-" + id)
			.param("platforms", platforms)
			.update();
		// Sin índice de búsqueda (lo recalcula el reindexado): solo casa por el título
		return id;
	}

	private void review(LoggedIn who, UUID item, int rating) {
		assertThat(send(who, "PUT", "/api/v1/items/" + item + "/reviews/me", "{\"rating\":%d}".formatted(rating)))
			.hasStatus(HttpStatus.CREATED);
	}

	private List<String> titles(String uri) {
		return JsonPath.read(body(send(null, "GET", uri, null)), "$.content[*].title");
	}

	private List<String> ids(String uri) {
		return JsonPath.read(body(send(null, "GET", uri, null)), "$.content[*].id");
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(15));
		while (!condition.getAsBoolean()) {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met in time");
			}
			Thread.sleep(200);
		}
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString();
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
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
