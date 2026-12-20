package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** Calidad del catálogo e importación guiada (ADR-082). */
@IntegrationTest
class CatalogQualityTests {

	static final HttpServer FAKE_API;

	static {
		try {
			FAKE_API = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			FAKE_API.createContext("/v1/sets", ex -> {
				String path = ex.getRequestURI().getPath();
				if (path.equals("/v1/sets")) {
					send(ex, """
							{"data": [{"code": "S-1", "name": "Castillo del Dragón Rojo"},
							          {"code": "S-2", "name": "Nave Estelar Azul"},
							          {"code": "S-3", "name": "Faro de la Costa"}]}
							""");
				}
				else {
					String id = path.substring("/v1/sets/".length());
					String name = switch (id) {
						case "S-1" -> "Castillo del Dragón Rojo";
						case "S-2" -> "Nave Estelar Azul";
						default -> null;
					};
					if (name == null) {
						ex.sendResponseHeaders(404, -1);
						ex.close();
						return;
					}
					send(ex, "{\"set\": {\"code\": \"%s\", \"name\": \"%s\", \"pieces\": 500}}".formatted(id, name));
				}
			});
			FAKE_API.start();
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	org.springframework.context.ApplicationContext context;

	LoggedIn admin;

	String slug;

	String hobbyId;

	String typeId;

	@BeforeEach
	void setUp() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		admin = auth.admin(jdbc);
		slug = "cq-" + UUID.randomUUID().toString().substring(0, 8);
		hobbyId = id(send(admin, "POST", "/api/v1/admin/hobbies", "{\"slug\":\"%s\",\"name\":{\"es\":\"Bloques\"}}".formatted(slug)));
		typeId = id(send(admin, "POST", "/api/v1/admin/hobbies/" + hobbyId + "/content-types",
				"{\"code\":\"SET\",\"name\":{\"es\":\"Set\"},\"collectible\":true}"));
		String draft = id(send(admin, "POST", "/api/v1/admin/content-types/" + typeId + "/schemas", "{}"));
		assertThat(send(admin, "PUT", "/api/v1/admin/schemas/" + draft, """
				{"attributes":[{"key":"pieces","label":{"es":"Piezas","en":"Pieces"},"type":"INTEGER","required":true},
				               {"key":"theme","label":{"es":"Tema"},"type":"TEXT"}]}
				""")).hasStatusOk();
		assertThat(send(admin, "POST", "/api/v1/admin/schemas/" + draft + "/publish", "{}")).hasStatusOk();
		assertThat(send(admin, "POST", "/api/v1/admin/hobbies/" + hobbyId + "/activate", "{}")).hasStatusOk();
	}

	@Test
	void incompleteItemsAndBulkDuplicates() {
		UUID complete = item("Torre completa", "Con todo", "{\"pieces\": 120}");
		UUID noDescription = item("Puente sin texto", null, "{\"pieces\": 80}");
		UUID noPieces = item("Barco sin piezas", "Descripción", "{\"theme\": \"Mar\"}");
		UUID first = item("Castillo del Dragón Rojo", "Uno", "{\"pieces\": 500}");
		UUID second = item("Castillo del Dragon Rojo.", "Otro", "{\"pieces\": 500}");
		jdbc.sql("UPDATE items SET cover_file_id = NULL WHERE id = :id").param("id", complete).update();

		String uri = "/api/v1/admin/items/incomplete?hobby=" + slug;
		assertThat(send(admin, "GET", uri + "&missing=ATTRIBUTES", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.totalElements").isEqualTo(1);
			assertThat(json).extractingPath("$.content[0].item.id").isEqualTo(noPieces.toString());
			assertThat(json).extractingPath("$.content[0].missingAttributes").asArray().containsExactly("Pieces");
		});
		assertThat(send(admin, "GET", uri + "&missing=DESCRIPTION", null)).bodyJson()
			.extractingPath("$.content[*].item.id")
			.asArray()
			.containsExactly(noDescription.toString());
		// Ninguno tiene portada: todos salen sin filtro
		assertThat(send(admin, "GET", uri, null)).bodyJson().extractingPath("$.totalElements").isEqualTo(5);

		// Prioridad (ADR-150): con portada, la fecha es media y solo la descripción no es pendiente
		UUID file = UUID.randomUUID();
		jdbc.sql("UPDATE items SET cover_file_id = :f WHERE id IN (:ids)")
			.param("f", file)
			.param("ids", java.util.List.of(complete, noDescription))
			.update();
		jdbc.sql("UPDATE items SET release_date = DATE '2020-01-01' WHERE id = :id").param("id", noDescription).update();
		assertThat(send(admin, "GET", uri, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.totalElements").isEqualTo(4);
			assertThat(json).extractingPath("$.content[0].priority").isEqualTo("HIGH");
			assertThat(json).extractingPath("$.content[3].priority").isEqualTo("MEDIUM");
			assertThat(json).extractingPath("$.content[3].item.id").isEqualTo(complete.toString());
		});
		assertThat(send(admin, "GET", uri + "&priority=LOW", null)).bodyJson()
			.extractingPath("$.content[*].item.id")
			.asArray()
			.containsExactly(noDescription.toString());
		assertThat(send(admin, "GET", "/api/v1/admin/items/incomplete/counts?hobby=" + slug, null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.high").isEqualTo(3);
				assertThat(json).extractingPath("$.medium").isEqualTo(1);
				assertThat(json).extractingPath("$.low").isEqualTo(1);
				assertThat(json).extractingPath("$.releaseDate").isEqualTo(4);
			});

		// Duplicados: la pareja de castillos, una sola vez
		String dup = "/api/v1/admin/items/duplicates?hobby=" + slug;
		assertThat(send(admin, "GET", "/api/v1/admin/items/duplicates", null)).hasStatus(HttpStatus.BAD_REQUEST);
		// Se comparan en segundo plano (ADR-192): mientras, dice cuántos faltan
		assertThat(send(admin, "GET", dup, null)).bodyJson().extractingPath("$.pending").asNumber().isNotEqualTo(0);
		compare();
		assertThat(send(admin, "GET", dup, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.pending").isEqualTo(0);
			assertThat(json).extractingPath("$.total").isEqualTo(1);
			assertThat(json).extractingPath("$.pairs").asArray().hasSize(1);
			assertThat(json).extractingPath("$.pairs[0].similarity").asNumber().satisfies(n -> assertThat(n.doubleValue()).isGreaterThanOrEqualTo(0.6));
			assertThat(json).extractingPath("$.pairs[*].item.id").asArray().containsAnyOf(first.toString(), second.toString());
		});
		assertThat(send(admin, "POST", "/api/v1/admin/items/duplicates/dismissals",
				"{\"itemId\":\"%s\",\"otherId\":\"%s\"}".formatted(second, first))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(admin, "POST", "/api/v1/admin/items/duplicates/dismissals",
				"{\"itemId\":\"%s\",\"otherId\":\"%s\"}".formatted(first, second))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(admin, "GET", dup, null)).bodyJson().extractingPath("$.pairs").asArray().isEmpty();

		// Sin permisos de catálogo: prohibido
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(send(ana, "GET", uri, null)).hasStatus(HttpStatus.FORBIDDEN);
		// El resumen de administración cuenta los incompletos
		java.util.List<Number> counts = JsonPath.read(body(send(admin, "GET", "/api/v1/admin/overview", null)),
				"$[?(@.key == 'incompleteItems')].value");
		assertThat(counts).singleElement().satisfies(v -> assertThat(v.longValue()).isGreaterThanOrEqualTo(4));
	}

	/** ADR-148: mismo título no basta si cambia el año o, en cartas, la edición o el número. */
	@Test
	void sameTitleFromAnotherYearOrSetIsNotADuplicate() {
		UUID old = item("Castillo Negro", "Uno", "{\"pieces\": 1, \"year\": 1984}");
		UUID remake = item("Castillo Negro", "Dos", "{\"pieces\": 1}");
		jdbc.sql("UPDATE items SET release_date = DATE '2022-08-01' WHERE id = :id").param("id", remake).update();
		String dup = "/api/v1/admin/items/duplicates?hobby=" + slug;
		compare();
		assertThat(send(admin, "GET", dup, null)).bodyJson().extractingPath("$.pairs").asArray().isEmpty();
		assertThat(send(admin, "GET", "/api/v1/admin/items/" + old + "/similar", null)).bodyJson()
			.extractingPath("$").asArray().isEmpty();
		// Sin año en uno de los dos, sí puede ser el mismo
		UUID undated = item("Castillo Negro", "Tres", "{\"pieces\": 1}");
		compare();
		assertThat(send(admin, "GET", dup, null)).bodyJson().extractingPath("$.pairs").asArray().hasSize(2);
		// Al cambiar el título se vuelve a comparar
		jdbc.sql("UPDATE items SET title = 'Faro' WHERE id = :id").param("id", undated).update();
		compare();
		assertThat(send(admin, "GET", dup, null)).bodyJson().extractingPath("$.pairs").asArray().isEmpty();
		jdbc.sql("DELETE FROM items WHERE id IN (:ids)").param("ids", java.util.List.of(old, remake, undated)).update();

		// Cartas: cambia la edición, el número o el juego
		jdbc.sql("UPDATE content_types SET set_grouping = CAST(:g AS jsonb) WHERE id = CAST(:t AS uuid)")
			.param("g", "{\"key\":\"setCode\",\"name\":\"set\",\"number\":\"collectorNumber\",\"rarity\":\"rarity\",\"group\":\"game\"}")
			.param("t", typeId)
			.update();
		assertThat(conflict(card("base1", "Base Set", "58/102"), card("jungle", "Jungle", "58"))).isTrue();
		assertThat(conflict(card("base1", "Base Set", "58"), card("base1", "Base Set", "60"))).isTrue();
		assertThat(conflict(card("base1", "Base Set", "058/102"), card("base1", "Base Set", "58"))).isFalse();
		// Otra fuente, otro código para la misma edición
		assertThat(conflict(card("base1", "Base Set", "58"), card("BS", "base set", "58"))).isFalse();
		assertThat(conflict(card("base1", "Base Set", "58"), "{}")).isFalse();
		assertThat(conflict("{\"game\":\"POKEMON\"}", "{\"game\":\"MAGIC\"}")).isTrue();
	}

	/** ADR-192: en un hobby con secciones (las cartas, por juego), cada una por separado. */
	@Test
	void adminListsOfACardHobbySplitByGame() {
		jdbc.sql("UPDATE content_types SET set_grouping = CAST(:g AS jsonb) WHERE id = CAST(:t AS uuid)")
			.param("g", "{\"key\":\"setCode\",\"name\":\"set\",\"number\":\"collectorNumber\",\"rarity\":\"rarity\",\"group\":\"game\"}")
			.param("t", typeId)
			.update();
		context.getBeansOfType(org.springframework.cache.CacheManager.class)
			.values()
			.forEach(m -> m.getCacheNames().forEach(n -> m.getCache(n).clear()));
		item("Pikachu brillante", "x", "{\"pieces\":1,\"game\":\"POKEMON\"}");
		item("Pikachu brillante", "x", "{\"pieces\":1,\"game\":\"POKEMON\"}");
		UUID magic = item("Loto Negro", "x", "{\"pieces\":1,\"game\":\"MAGIC\"}");
		item("Dados sueltos", "x", "{\"pieces\":1}");
		compare();
		total("/items?", "none", 1);
		total("/items/incomplete?missing=COVER&", "none", 1);
		total("/items?", "POKEMON", 2);
		total("/items?", "MAGIC", 1);
		total("/items/incomplete?missing=COVER&", "POKEMON", 2);
		total("/items/duplicates?", "POKEMON", 1);
		total("/items/duplicates?", "MAGIC", 0);

		jdbc.sql("UPDATE items SET status = 'PENDING_REVIEW' WHERE id = :id").param("id", magic).update();
		total("/items/pending?", "MAGIC", 1);
		total("/items/pending?", "POKEMON", 0);
		java.util.List<String> sections = JsonPath.read(
				body(send(admin, "GET", "/api/v1/admin/items/pending/counts", null)),
				"$[?(@.hobby == '" + slug + "' && @.count == 1)].section");
		assertThat(sections).containsExactly("MAGIC");
	}

	private void total(String path, String section, int expected) {
		String json = body(send(admin, "GET", "/api/v1/admin" + path + "hobby=" + slug + "&section=" + section, null));
		Number total = JsonPath.read(json, path.contains("duplicates") ? "$.total" : "$.totalElements");
		assertThat(total.intValue()).as(path + section).isEqualTo(expected);
	}

	private void compare() {
		org.springframework.test.util.ReflectionTestUtils.invokeMethod(context.getBean("duplicateIndex"), "indexPending");
	}

	private static String card(String code, String set, String number) {
		return "{\"setCode\":\"%s\",\"set\":\"%s\",\"collectorNumber\":\"%s\"}".formatted(code, set, number);
	}

	private boolean conflict(String a, String b) {
		return jdbc.sql("""
				SELECT hc_item_conflict(NULL, CAST(:a AS jsonb), NULL, CAST(:b AS jsonb), set_grouping)
				FROM content_types WHERE id = CAST(:t AS uuid)
				""").param("a", a).param("b", b).param("t", typeId).query(Boolean.class).single();
	}

	@Test
	void guidedImportWarnsAboutDuplicatesAndImportsInBulk() {
		UUID existing = item("Castillo del Dragón Rojo", "Ya está", "{\"pieces\": 500}");
		String base = "http://127.0.0.1:" + FAKE_API.getAddress().getPort() + "/v1";
		String rest = """
				{"baseUrl": "%s", "searchPath": "/sets?q={query}", "resultsPath": "data", "detailPath": "/sets/{id}",
				 "detailResultPath": "set", "idPath": "code", "titlePath": "name", "attributes": {"pieces": "pieces"}}
				""".formatted(base);
		MvcTestResult created = send(admin, "POST", "/api/v1/admin/integrations",
				"{\"name\":\"Sets %s\",\"hobby\":\"%s\",\"contentType\":\"SET\",\"rest\":%s}".formatted(slug, slug, rest));
		assertThat(created).hasStatus(HttpStatus.CREATED);
		String code = JsonPath.read(body(created), "$.code");
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/" + code,
				"{\"active\":true,\"mapping\":{\"rest\":%s},\"credentials\":{}}".formatted(rest))).hasStatusOk();

		// La búsqueda avisa del posible duplicado
		assertThat(send(admin, "GET", "/api/v1/integrations/" + code + "/search?q=s", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].similarItemId").isEqualTo(existing.toString());
			assertThat(json).extractingPath("$[0].similarItemTitle").isEqualTo("Castillo del Dragón Rojo");
			assertThat(json).extractingPath("$[1].similarItemId").isNull();
		});

		// Lote: dos se importan, uno falla y no detiene el resto; repetir no duplica
		String batch = "/api/v1/admin/integrations/" + code + "/imports";
		assertThat(send(admin, "POST", batch, "{\"externalIds\":[\"S-2\",\"S-3\",\"S-1\"]}")).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[*].status").asArray().containsExactly("CREATED", "FAILED", "CREATED");
			assertThat(json).extractingPath("$[0].itemId").isNotNull();
			assertThat(json).extractingPath("$[1].error").isNotNull();
		});
		assertThat(send(admin, "POST", batch, "{\"externalIds\":[\"S-2\"]}")).bodyJson()
			.extractingPath("$[0].status")
			.isEqualTo("EXISTING");
		assertThat(send(admin, "POST", batch, "{\"externalIds\":[]}")).hasStatus(HttpStatus.BAD_REQUEST);
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(send(ana, "POST", batch, "{\"externalIds\":[\"S-2\"]}")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "DELETE", "/api/v1/admin/integrations/" + code, null)).hasStatus(HttpStatus.NO_CONTENT);
	}

	private UUID item(String title, String description, String attributes) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, description, attributes, origin, status)
				VALUES (:id, CAST(:h AS uuid), CAST(:t AS uuid), 1, :title, :slug, :description, CAST(:attributes AS jsonb), 'ADMIN', 'PUBLISHED')
				""")
			.param("id", id)
			.param("h", hobbyId)
			.param("t", typeId)
			.param("title", title)
			.param("slug", "cq-" + id)
			.param("description", description)
			.param("attributes", attributes)
			.update();
		return id;
	}

	private static String id(MvcTestResult result) {
		return JsonPath.read(body(result), "$.id");
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static void send(HttpExchange ex, String json) throws IOException {
		byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().add("Content-Type", "application/json");
		ex.sendResponseHeaders(200, bytes.length);
		try (OutputStream out = ex.getResponseBody()) {
			out.write(bytes);
		}
	}

}
