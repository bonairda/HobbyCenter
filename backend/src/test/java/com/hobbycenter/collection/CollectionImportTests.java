package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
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

import tools.jackson.databind.json.JsonMapper;

/**
 * Traer la colección desde un CSV (ADR-096): emparejar por título exacto, parecido (dudoso), código
 * e id, leer valores en español (decimales con coma, estado «bueno») y guardar lo confirmado.
 */
@IntegrationTest
class CollectionImportTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	JsonMapper json;

	@Test
	void previewMatchesRowsAndApplySavesThem() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID exact = item("Leyendas del Bosque " + suffix);
		UUID similar = item("Crónicas del Desierto " + suffix);
		UUID byCode = item("Juego con código " + suffix);
		UUID byId = item("Juego por id " + suffix);
		String code = "84" + suffix.replaceAll("[^0-9]", "1").substring(0, 6) + "1234";
		jdbc.sql("INSERT INTO item_codes (code, item_id) VALUES (:c, :i)").param("c", code).param("i", byCode).update();

		String csv = """
				titulo;codigo;item_id;cantidad;estado;precio;notas
				leyendas del bosque %1$s;;;2;bueno;12,50;"Firmado; con dedicatoria"
				Cronicas del Desierto %1$s edición;;;1;;;
				;%2$s;;1;;;
				;;%3$s;1;;;
				Algo que no existe en absoluto %1$s;;;1;;;
				Fila mala %1$s;;;dos;;;
				""".formatted(suffix, code, byId);
		MvcTestResult preview = send(ana, "/api/v1/me/items/import/preview",
				json.writeValueAsString(Map.of("hobby", "gaming", "csv", csv)));
		assertThat(preview).hasStatusOk().bodyJson().satisfies(j -> {
			assertThat(j).extractingPath("$.total").isEqualTo(6);
			assertThat(j).extractingPath("$.matched").isEqualTo(3);
			assertThat(j).extractingPath("$.doubtful").isEqualTo(1);
			assertThat(j).extractingPath("$.notFound").isEqualTo(1);
			assertThat(j).extractingPath("$.invalid").isEqualTo(1);
			assertThat(j).extractingPath("$.rows[0].candidate.itemId").isEqualTo(exact.toString());
			assertThat(j).extractingPath("$.rows[0].data.quantity").isEqualTo(2);
			assertThat(j).extractingPath("$.rows[0].data.condition").isEqualTo("GOOD");
			assertThat(j).extractingPath("$.rows[0].data.purchasePriceCents").isEqualTo(1250);
			assertThat(j).extractingPath("$.rows[0].data.notes").isEqualTo("Firmado; con dedicatoria");
			assertThat(j).extractingPath("$.rows[1].match").isEqualTo("DOUBTFUL");
			assertThat(j).extractingPath("$.rows[1].candidate.itemId").isEqualTo(similar.toString());
			assertThat(j).extractingPath("$.rows[2].candidate.itemId").isEqualTo(byCode.toString());
			assertThat(j).extractingPath("$.rows[3].candidate.itemId").isEqualTo(byId.toString());
			assertThat(j).extractingPath("$.rows[5].error").isEqualTo("invalid-quantity");
		});

		// Se confirman las seguras y la dudosa
		List<Map<String, Object>> rows = JsonPath.read(AuthTestSupport.contentOf(preview.getResponse()),
				"$.rows");
		List<Map<String, Object>> apply = rows.stream()
			.filter(r -> r.get("candidate") != null)
			.map(r -> Map.<String, Object>of("itemId", ((Map<?, ?>) r.get("candidate")).get("itemId"), "data", r.get("data")))
			.toList();
		assertThat(send(ana, "/api/v1/me/items/import", json.writeValueAsString(Map.of("rows", apply)))).bodyJson()
			.satisfies(j -> {
				assertThat(j).extractingPath("$.saved").isEqualTo(4);
				assertThat(j).extractingPath("$.errors.length()").isEqualTo(0);
			});
		assertThat(mvc.get().uri("/api/v1/me/items/" + exact).header(HttpHeaders.AUTHORIZATION, ana.bearer())).bodyJson()
			.satisfies(j -> {
				assertThat(j).extractingPath("$.inCollection").isEqualTo(true);
				assertThat(j).extractingPath("$.quantity").isEqualTo(2);
			});
	}

	/** ADR-148: el año y la edición deciden entre dos que se llaman igual; si no se sabe, se pregunta. */
	@Test
	void yearAndSetTellApartItemsWithTheSameTitle() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String suffix = UUID.randomUUID().toString().substring(0, 8);
		UUID old = item("Guarida Oscura " + suffix);
		UUID remake = item("Guarida Oscura " + suffix);
		jdbc.sql("UPDATE items SET release_date = DATE '2005-01-11' WHERE id = :id").param("id", old).update();
		jdbc.sql("UPDATE items SET release_date = DATE '2023-03-24' WHERE id = :id").param("id", remake).update();
		String csv = """
				titulo;lanzamiento
				Guarida Oscura %1$s;2005
				Guarida Oscura %1$s;2023
				Guarida Oscura %1$s;1999
				""".formatted(suffix);
		assertThat(send(ana, "/api/v1/me/items/import/preview",
				json.writeValueAsString(Map.of("hobby", "gaming", "csv", csv)))).bodyJson().satisfies(j -> {
					assertThat(j).extractingPath("$.rows[*].match").isEqualTo(List.of("MATCHED", "MATCHED", "DOUBTFUL"));
					assertThat(j).extractingPath("$.rows[0].candidate.itemId").isEqualTo(old.toString());
					assertThat(j).extractingPath("$.rows[1].candidate.itemId").isEqualTo(remake.toString());
					assertThat(j).extractingPath("$.rows[1].candidate.detail").isEqualTo("2023");
				});

		UUID base = card("Ratón Eléctrico " + suffix, "base1", "Base Set", "58");
		UUID jungle = card("Ratón Eléctrico " + suffix, "base2", "Jungle", "60");
		String cards = """
				titulo;edicion;numero
				Ratón Eléctrico %1$s;Base Set;058/102
				Ratón Eléctrico %1$s;base2;
				Ratón Eléctrico %1$s;Base Set;99
				Ratón Eléctrico %1$s;;
				""".formatted(suffix);
		assertThat(send(ana, "/api/v1/me/items/import/preview",
				json.writeValueAsString(Map.of("hobby", "tcg", "csv", cards)))).bodyJson().satisfies(j -> {
					assertThat(j).extractingPath("$.rows[*].match")
						.isEqualTo(List.of("MATCHED", "MATCHED", "DOUBTFUL", "DOUBTFUL"));
					assertThat(j).extractingPath("$.rows[0].candidate.itemId").isEqualTo(base.toString());
					assertThat(j).extractingPath("$.rows[0].candidate.detail").isEqualTo("Base Set #58");
					assertThat(j).extractingPath("$.rows[1].candidate.itemId").isEqualTo(jungle.toString());
				});
	}

	private UUID card(String title, String code, String set, String number) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED',
				       jsonb_build_object('game', 'POKEMON', 'setCode', :code, 'set', :set, 'collectorNumber', :num)
				FROM content_types t WHERE t.id = CAST('01900000-0000-7000-8000-000000000902' AS uuid)
				""")
			.param("id", id)
			.param("title", title)
			.param("slug", "imp-" + id)
			.param("code", code)
			.param("set", set)
			.param("num", number)
			.update();
		return id;
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "imp-" + id).update();
		return id;
	}

	private MvcTestResult send(LoggedIn who, String uri, String body) {
		return mvc.post()
			.uri(uri)
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

}
