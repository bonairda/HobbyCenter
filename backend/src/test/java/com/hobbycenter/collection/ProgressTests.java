package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.content.ItemImporter;
import com.jayway.jsonpath.JsonPath;

/** Por dónde vas, votos por episodio y orden por popularidad (ADR-121). */
@IntegrationTest
class ProgressTests {

	private static final String HOBBY = "01900000-0000-7000-8000-000000000801";

	private static final String ANIME = "01900000-0000-7000-8000-000000000802";

	private static final String MANGA = "01900000-0000-7000-8000-000000000803";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ItemImporter importer;

	LoggedIn ana;

	LoggedIn bob;

	@BeforeEach
	void setUp() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		ana = auth.registerVerifyAndLogin();
		bob = auth.registerVerifyAndLogin();
	}

	@Test
	void episodeProgressDrivesTheTracking() {
		UUID item = item(ANIME, "Doce episodios", "{\"episodes\": 12}");
		String uri = "/api/v1/me/items/" + item;
		assertThat(send(ana, "GET", uri, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.units[0].key").isEqualTo("episode");
			assertThat(json).extractingPath("$.units[0].total").isEqualTo(12);
		});

		// Apuntar un episodio empieza el seguimiento
		assertThat(progress(ana, item, "episode", 3)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.trackingStatus").isEqualTo("IN_PROGRESS");
			assertThat(json).extractingPath("$.progress.episode").isEqualTo(3);
			assertThat(json).extractingPath("$.progress.percent").isEqualTo(25);
			assertThat(json).extractingPath("$.startedAt").isNotNull();
			assertThat(json).extractingPath("$.inCollection").isEqualTo(false);
		});
		// Pasarse del final lo deja en el último y lo termina; volver atrás lo reabre
		assertThat(progress(ana, item, "episode", 40)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.trackingStatus").isEqualTo("COMPLETED");
			assertThat(json).extractingPath("$.progress.episode").isEqualTo(12);
			assertThat(json).extractingPath("$.progress.percent").isEqualTo(100);
			assertThat(json).extractingPath("$.finishedAt").isNotNull();
		});
		MvcTestResult back = progress(ana, item, "episode", 11);
		assertThat(back).bodyJson().extractingPath("$.trackingStatus").isEqualTo("IN_PROGRESS");
		assertThat(JsonPath.<Object>read(body(back), "$.finishedAt")).isNull();

		// Marcarlo como terminado a mano rellena los episodios
		assertThat(send(ana, "PATCH", uri, "{\"trackingStatus\":\"COMPLETED\"}")).bodyJson()
			.extractingPath("$.progress.episode")
			.isEqualTo(12);

		assertThat(progress(ana, item, "chapter", 3)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(progress(ana, item, "episode", -1)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "PATCH", uri, "{\"progress\":{\"episode\":\"tres\"}}")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void mangaKeepsChapterAndVolume() {
		UUID item = item(MANGA, "En emision", "{\"volumes\": 10}");
		progress(ana, item, "chapter", 45);
		// Sin total de capítulos el porcentaje sale de los tomos, y acabarlos no lo da por terminado
		assertThat(progress(ana, item, "volume", 10)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.progress.chapter").isEqualTo(45);
			assertThat(json).extractingPath("$.progress.volume").isEqualTo(10);
			assertThat(json).extractingPath("$.progress.percent").isEqualTo(100);
			assertThat(json).extractingPath("$.trackingStatus").isEqualTo("IN_PROGRESS");
		});
		assertThat(body(send(ana, "GET", "/api/v1/me/items/export", null))).contains(",45,,\r\n");
	}

	/** Al día en una serie en emisión no es haberla terminado (ADR-210). */
	@Test
	void caughtUpWithAnOngoingSeriesIsNotFinished() {
		UUID running = series("En marcha", "{\"episodes\": 19, \"status\": \"RETURNING\"}");
		UUID ended = series("Terminada", "{\"episodes\": 19, \"status\": \"ENDED\"}");
		assertThat(progress(ana, running, "episode", 19)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.trackingStatus").isEqualTo("WATCHING");
			assertThat(json).extractingPath("$.progress.percent").isEqualTo(100);
		});
		assertThat(progress(ana, ended, "episode", 19)).bodyJson()
			.extractingPath("$.trackingStatus")
			.isEqualTo("COMPLETED");
	}

	/** Un doble toque: las dos peticiones crean la misma fila y ninguna puede acabar en error del servidor. */
	@Test
	void savingTheSameItemTwiceAtOnceNeverFails() throws Exception {
		for (int n = 0; n < 5; n++) {
			UUID item = item(ANIME, "Doble toque " + n, "{}");
			java.util.concurrent.Callable<Integer> save = () -> send(ana, "PATCH", "/api/v1/me/items/" + item,
					"{\"trackingStatus\":\"PLANNED\"}").getResponse()
				.getStatus();
			try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
				for (var done : pool.invokeAll(List.of(save, save, save, save))) {
					assertThat(done.get()).isIn(200, 409);
				}
			}
		}
	}

	private UUID series(String title, String attributes) {
		UUID id = UUID.randomUUID();
		jdbc.sql("SELECT h.id::text AS hobby, t.id::text AS type FROM content_types t JOIN hobbies h ON h.id = t.hobby_id "
				+ "WHERE h.slug = 'screen' AND t.code = 'SERIES'")
			.query((rs, row) -> {
				insert(id, rs.getString("hobby"), rs.getString("type"), title, attributes);
				return id;
			})
			.single();
		return id;
	}

	@Test
	void importKeepsTheEpisode() {
		UUID item = item(ANIME, "Importado", "{\"episodes\": 24}");
		String rows = "{\"rows\":[{\"itemId\":\"%s\",\"data\":{\"trackingStatus\":\"IN_PROGRESS\",\"progress\":{\"count\":7}}}]}"
			.formatted(item);
		assertThat(send(ana, "POST", "/api/v1/me/items/import", rows)).hasStatusOk();
		assertThat(send(ana, "GET", "/api/v1/me/items/" + item, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.progress.episode").isEqualTo(7);
			assertThat(json).doesNotHavePath("$.progress.count");
		});
	}

	@Test
	void episodesAreRatedOnceByPerson() {
		UUID item = item(ANIME, "Votable", "{\"episodes\": 60}");
		String parts = "/api/v1/items/" + item + "/parts";
		assertThat(send(null, "PUT", parts + "/2/rating", "{\"rating\":8}")).hasStatus(HttpStatus.UNAUTHORIZED);
		send(ana, "PUT", parts + "/2/rating", "{\"rating\":3}");
		send(ana, "PUT", parts + "/2/rating", "{\"rating\":8}");
		assertThat(send(bob, "PUT", parts + "/2/rating", "{\"rating\":9}")).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.average").isEqualTo(8.5);
			assertThat(json).extractingPath("$.votes").isEqualTo(2);
			assertThat(json).extractingPath("$.mine").isEqualTo(9);
		});
		assertThat(send(ana, "GET", parts, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.label").isEqualTo("Episodio");
			assertThat(json).extractingPath("$.count").isEqualTo(60);
			assertThat(json).extractingPath("$.totalPages").isEqualTo(2);
			assertThat(json).extractingPath("$.parts.length()").isEqualTo(50);
			assertThat(json).extractingPath("$.parts[1].mine").isEqualTo(8);
		});
		// Abre por la página de por dónde va
		assertThat(send(ana, "GET", parts + "?upTo=51", null)).bodyJson().extractingPath("$.parts[0].number").isEqualTo(51);
		assertThat(JsonPath.<Object>read(body(send(null, "GET", parts, null)), "$.parts[1].mine")).isNull();

		assertThat(send(ana, "PUT", parts + "/61/rating", "{\"rating\":8}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "PUT", parts + "/1/rating", "{\"rating\":11}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(bob, "DELETE", parts + "/2/rating", null)).bodyJson().extractingPath("$.average").isEqualTo(8.0);
	}

	@Test
	void withoutATotalTheListReachesWhereYouAre() {
		UUID item = item(MANGA, "Sin final", "{}");
		String parts = "/api/v1/items/" + item + "/parts";
		assertThat(send(null, "GET", parts, null)).bodyJson().extractingPath("$.count").isEqualTo(0);
		assertThat(send(ana, "GET", parts + "?upTo=1100", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.count").isEqualTo(1100);
			assertThat(json).extractingPath("$.label").isEqualTo("Capítulo");
		});
		assertThat(send(ana, "PUT", parts + "/1100/rating", "{\"rating\":10}")).hasStatusOk();
		assertThat(send(null, "GET", parts, null)).bodyJson().extractingPath("$.count").isEqualTo(1100);
	}

	@Test
	void typesWithoutUnitsAreNotRatedByParts() {
		UUID game = UUID.randomUUID();
		insert(game, "01900000-0000-7000-8000-000000000701", "01900000-0000-7000-8000-000000000702", "Juego", "{}");
		assertThat(send(ana, "GET", "/api/v1/items/" + game + "/parts", null)).bodyJson().extractingPath("$.count").isEqualTo(0);
		assertThat(send(ana, "PUT", "/api/v1/items/" + game + "/parts/1/rating", "{\"rating\":8}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "PATCH", "/api/v1/me/items/" + game, "{\"trackingStatus\":\"PLAYING\",\"progress\":{\"percent\":40}}"))
			.bodyJson()
			.extractingPath("$.progress.percent")
			.isEqualTo(40);
	}

	/** Los libros van por páginas: se apuntan, pero no se votan de una en una (ADR-303). */
	@Test
	void booksGoByPages() {
		String[] type = jdbc.sql("SELECT t.hobby_id, t.id FROM content_types t JOIN hobbies h ON h.id = t.hobby_id "
				+ "WHERE h.slug = 'books' AND t.code = 'BOOK'")
			.query((rs, n) -> new String[] { rs.getString(1), rs.getString(2) })
			.single();
		UUID book = UUID.randomUUID();
		insert(book, type[0], type[1], "Libro", "{\"pages\":200}");
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + book + "/progress", "{\"unit\":\"page\",\"value\":50}"))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.progress.percent").isEqualTo(25);
				assertThat(json).extractingPath("$.units[0].parts").isEqualTo(false);
			});
		assertThat(send(ana, "GET", "/api/v1/items/" + book + "/parts", null)).bodyJson().extractingPath("$.count").isEqualTo(0);
		UUID unknown = UUID.randomUUID();
		insert(unknown, type[0], type[1], "Sin páginas", "{}");
		assertThat(send(ana, "GET", "/api/v1/me/items/" + unknown, null)).bodyJson().extractingPath("$.units").asArray().isEmpty();
	}

	@Test
	void relevanceIsPopularityAndBestMatch() {
		String word = "zq" + UUID.randomUUID().toString().substring(0, 6);
		UUID contains = item(ANIME, "A " + word, "{}");
		UUID longer = item(ANIME, word + " segunda parte", "{}");
		UUID exact = item(ANIME, word, "{}");
		UUID longerPopular = item(ANIME, word + " z", "{}");
		importer.rankByPopularity(List.of(longerPopular, contains, longer, exact));
		String uri = "/api/v1/items?hobby=anime-manga&size=100";
		// Buscando: igual, empieza por (lo más popular antes) y contiene
		assertThat(ids(uri + "&q=" + word)).containsExactly(exact, longerPopular, longer, contains);
		// Sin buscar: por popularidad, y no por título
		assertThat(ids(uri)).containsSubsequence(longerPopular, contains, longer, exact);
		assertThat(ids(uri + "&sort=title")).containsSubsequence(contains, exact, longer, longerPopular);
	}

	// --- Utilidades --------------------------------------------------------------------------

	private List<UUID> ids(String uri) {
		return JsonPath.<List<String>>read(body(send(null, "GET", uri, null)), "$.content[*].id")
			.stream()
			.map(UUID::fromString)
			.toList();
	}

	private UUID item(String type, String title, String attributes) {
		UUID id = UUID.randomUUID();
		insert(id, HOBBY, type, title, attributes);
		return id;
	}

	private void insert(UUID id, String hobby, String type, String title, String attributes) {
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes)
				VALUES (:id, CAST(:hobby AS uuid), CAST(:type AS uuid), 1, :title, :slug, 'ADMIN', 'PUBLISHED', CAST(:attrs AS jsonb))
				""")
			.param("id", id)
			.param("hobby", hobby)
			.param("type", type)
			.param("title", title)
			.param("slug", "p-" + id)
			.param("attrs", attributes)
			.update();
	}

	private MvcTestResult progress(LoggedIn who, UUID item, String unit, int value) {
		return send(who, "PUT", "/api/v1/me/items/" + item + "/progress", "{\"unit\":\"%s\",\"value\":%d}".formatted(unit, value));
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
		request.header(HttpHeaders.ACCEPT_LANGUAGE, "es");
		if (who != null) {
			request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		}
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
