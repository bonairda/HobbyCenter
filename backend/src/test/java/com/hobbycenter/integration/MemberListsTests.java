package com.hobbycenter.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

/** Listas de otras webs por nombre de usuario (ADR-135), contra servidores falsos con su formato. */
@IntegrationTest
class MemberListsTests {

	static HttpServer server;

	@BeforeAll
	static void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/anilist", MemberListsTests::anilist);
		server.createContext("/mal/", MemberListsTests::mal);
		server.createContext("/lb/", MemberListsTests::letterboxd);
		server.createContext("/trakt/", MemberListsTests::trakt);
		server.start();
	}

	@AfterAll
	static void stop() {
		server.stop(0);
	}

	@DynamicPropertySource
	static void props(DynamicPropertyRegistry registry) {
		for (String[] p : List.of(new String[] { "anilist", "/anilist" }, new String[] { "myanimelist", "/mal" },
				new String[] { "letterboxd", "/lb" }, new String[] { "trakt", "/trakt" })) {
			registry.add("hobbycenter.integration." + p[0] + ".api-url",
					() -> "http://127.0.0.1:" + server.getAddress().getPort() + p[1]);
			registry.add("hobbycenter.integration." + p[0] + ".min-interval", () -> "0ms");
		}
	}

	private static final String DAY = "{\"year\":%d,\"month\":%d,\"day\":%d}";

	static void anilist(HttpExchange ex) throws IOException {
		String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		if (body.contains("MediaListCollection")) {
			if (!body.contains("\"Ana_Lista\"")) {
				reply(ex, 404, "{\"errors\":[{\"message\":\"User not found\",\"status\":404}],\"data\":{\"MediaListCollection\":null}}");
				return;
			}
			String none = "{\"year\":null,\"month\":null,\"day\":null}";
			String lists = body.contains("\"MANGA\"")
					? "[{\"entries\":[" + entry("PLANNING", 0, 0, none, none, 930013, "Manga pendiente", false) + "]}]"
					: "[{\"entries\":["
							+ entry("CURRENT", 9, 12, DAY.formatted(2026, 1, 2), none, 930021, "Serie en curso", false) + ","
							+ entry("COMPLETED", 0, 24, DAY.formatted(2025, 5, 5), DAY.formatted(2025, 1, 1), 930022,
									"Fechas del reves", false)
							+ "," + entry("COMPLETED", 5, 1, none, none, 930099, "Para adultos", true)
							// También en una lista propia: no se repite
							+ "]},{\"entries\":["
							+ entry("CURRENT", 9, 12, none, none, 930021, "Serie en curso", false) + "]}]";
			reply(ex, 200, "{\"data\":{\"MediaListCollection\":{\"hasNextChunk\":false,\"lists\":" + lists + "}}}");
		}
		else if (body.contains("idMal_in")) {
			reply(ex, 200, body.contains("type: ANIME") ? "{\"data\":{\"p0\":{\"media\":[{\"id\":930021,\"idMal\":555}]}}}"
					: "{\"data\":{\"p0\":{\"media\":[]}}}");
		}
		else {
			StringBuilder media = new StringBuilder();
			for (String id : List.of("930021", "930022", "930013")) {
				if (body.contains(id)) {
					media.append(media.isEmpty() ? "" : ",").append("""
							{"id":%s,"type":"%s","format":"TV","status":"FINISHED","episodes":24,"genres":[],"updatedAt":1700000000,
							 "title":{"romaji":"Obra %s"},"startDate":{"year":2020},"coverImage":{},"studios":{"nodes":[]},"staff":{"edges":[]}}
							""".formatted(id, id.equals("930013") ? "MANGA" : "ANIME", id));
				}
			}
			reply(ex, 200, "{\"data\":{\"Page\":{\"media\":[" + media + "]}}}");
		}
	}

	static String entry(String status, int score, int progress, String start, String end, int id, String title,
			boolean adult) {
		return """
				{"status":"%s","score":%d,"progress":%d,"notes":null,"startedAt":%s,"completedAt":%s,
				 "media":{"id":%d,"isAdult":%s,"title":{"romaji":"%s","english":null}}}
				""".formatted(status, score, progress, start, end, id, adult, title);
	}

	static void mal(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();
		if (!"clave-buena".equals(ex.getRequestHeaders().getFirst("X-MAL-CLIENT-ID"))) {
			reply(ex, 400, "{\"message\":\"Invalid client id\",\"error\":\"bad_request\"}");
		}
		else if (path.contains("/privada/")) {
			reply(ex, 403, "{\"error\":\"not_permitted\"}");
		}
		else if (path.endsWith("/animelist")) {
			reply(ex, 200, """
					{"data":[{"node":{"id":555,"title":"En MyAnimeList"},"list_status":{"status":"on_hold","score":7,
					 "num_episodes_watched":3,"start_date":"2024-03-01","comments":"A medias"}},
					 {"node":{"id":777,"title":"AniList no la conoce"},"list_status":{"status":"completed","score":0,
					 "num_episodes_watched":12,"finish_date":"2024-05"}}],"paging":{}}""");
		}
		else {
			reply(ex, 200, "{\"data\":[],\"paging\":{}}");
		}
	}

	static void letterboxd(HttpExchange ex) throws IOException {
		if (!ex.getRequestURI().getPath().equals("/lb/ana/rss/")) {
			reply(ex, 404, "");
			return;
		}
		reply(ex, 200, """
				<?xml version='1.0' encoding='utf-8'?>
				<rss version="2.0" xmlns:letterboxd="https://letterboxd.com" xmlns:tmdb="https://themoviedb.org"><channel>
				<item><title>Alien</title><letterboxd:watchedDate>2026-12-01</letterboxd:watchedDate>
				 <letterboxd:filmTitle>Alien</letterboxd:filmTitle><letterboxd:memberRating>4.5</letterboxd:memberRating>
				 <tmdb:movieId>348</tmdb:movieId></item>
				<item><title>Alien</title><letterboxd:watchedDate>2020-12-01</letterboxd:watchedDate>
				 <letterboxd:filmTitle>Alien</letterboxd:filmTitle><tmdb:movieId>348</tmdb:movieId></item>
				<item><title>Mis favoritas</title></item>
				</channel></rss>""");
	}

	static void trakt(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();
		if (!"clave-buena".equals(ex.getRequestHeaders().getFirst("trakt-api-key"))) {
			reply(ex, 403, "");
			return;
		}
		if (path.contains("/privada/")) {
			reply(ex, 401, "");
			return;
		}
		String show = "\"show\":{\"title\":\"Dark\",\"aired_episodes\":26,\"ids\":{\"trakt\":1,\"tmdb\":70523}}";
		String movie = "\"movie\":{\"title\":\"Dune\",\"ids\":{\"trakt\":9,\"tmdb\":438631}}";
		reply(ex, 200, switch (path.substring(path.indexOf("/ana/") + 5)) {
			case "watched/shows" -> "[{\"last_watched_at\":\"2026-01-01T10:00:00.000Z\"," + show
					+ ",\"seasons\":[{\"number\":0,\"episodes\":[{}]},{\"number\":1,\"episodes\":[{},{}]}]}]";
			case "ratings/shows" -> "[{\"rating\":8," + show + "}]";
			case "watchlist/movies" -> "[{" + movie + "}]";
			default -> "[]";
		});
	}

	static void reply(HttpExchange ex, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
		ex.getResponseBody().write(bytes);
		ex.close();
	}

	// --- Pruebas ------------------------------------------------------------------------------

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	JsonMapper json;

	@Test
	void anilistListBecomesTheStartingCollection() {
		jdbc.sql("UPDATE integrations SET active = true WHERE code = 'ANILIST'").update();
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		// También vale pegar la dirección del perfil
		MvcTestResult preview = preview(ana, "anime-manga", "ANILIST", "https://anilist.co/user/Ana_Lista/animelist");
		assertThat(preview).hasStatusOk().bodyJson().satisfies(j -> {
			assertThat(j).extractingPath("$.total").isEqualTo(3);
			assertThat(j).extractingPath("$.toAdd").isEqualTo(3);
			assertThat(j).extractingPath("$.rows[0].match").isEqualTo("NEW");
			assertThat(j).extractingPath("$.rows[0].data.trackingStatus").isEqualTo("IN_PROGRESS");
			assertThat(j).extractingPath("$.rows[0].data.personalRating").isEqualTo(9);
			assertThat(j).extractingPath("$.rows[0].data.startedAt").isEqualTo("2026-01-02");
			assertThat(j).extractingPath("$.rows[1].data.startedAt").isNull();
			assertThat(j).extractingPath("$.rows[1].data.finishedAt").isEqualTo("2025-01-01");
			assertThat(j).extractingPath("$.rows[2].data.trackingStatus").isEqualTo("PLANNED");
			assertThat(j).extractingPath("$.rows[2].data.inCollection").isNull();
		});
		assertThat(apply(ana, "ANILIST", preview)).hasStatusOk().bodyJson().satisfies(j -> {
			assertThat(j).extractingPath("$.saved").isEqualTo(3);
			assertThat(j).extractingPath("$.errors.length()").isEqualTo(0);
		});
		UUID series = jdbc.sql("SELECT item_id FROM external_references WHERE external_id = '930021'")
			.query(UUID.class)
			.single();
		assertThat(mvc.get().uri("/api/v1/me/items/" + series).header(HttpHeaders.AUTHORIZATION, ana.bearer())).bodyJson()
			.satisfies(j -> {
				// Un anime no se tiene: se sigue
				assertThat(j).extractingPath("$.inCollection").isEqualTo(false);
				assertThat(j).extractingPath("$.trackingStatus").isEqualTo("IN_PROGRESS");
				assertThat(j).extractingPath("$.progress.episode").isEqualTo(12);
				assertThat(j).extractingPath("$.personalRating").isEqualTo(9);
			});
		// La segunda vez ya están en el catálogo
		assertThat(preview(ana, "anime-manga", "ANILIST", "Ana_Lista")).bodyJson().extractingPath("$.matched").isEqualTo(3);
		assertThat(preview(ana, "anime-manga", "ANILIST", "nadie")).hasStatus(HttpStatus.NOT_FOUND)
			.bodyJson().extractingPath("$.type").asString().contains("list-user-not-found");
		assertThat(preview(ana, "anime-manga", "ANILIST", "../otra")).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(preview(ana, "gaming", "ANILIST", "Ana_Lista")).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
	}

	@Test
	void sourcesWithKeyAppearWhenItIsSaved() {
		jdbc.sql("UPDATE integrations SET active = true WHERE code = 'ANILIST'").update();
		jdbc.sql("DELETE FROM member_list_keys").update();
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn admin = auth.admin(jdbc);
		assertThat(sources(ana, "anime-manga")).containsExactly("ANILIST");
		assertThat(preview(ana, "anime-manga", "MYANIMELIST", "ana")).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
		assertThat(saveKey(ana, "MYANIMELIST", "clave-buena")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(saveKey(admin, "MYANIMELIST", "clave-mala")).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
		assertThat(saveKey(admin, "TRAKT", "clave-mala")).hasStatus(HttpStatus.UNPROCESSABLE_ENTITY);
		MvcTestResult saved = saveKey(admin, "MYANIMELIST", "clave-buena");
		assertThat(saved).hasStatusOk();
		assertThat(AuthTestSupport.contentOf(saved.getResponse())).doesNotContain("clave-buena");
		assertThat(saveKey(admin, "TRAKT", "clave-buena")).hasStatusOk();
		assertThat(sources(ana, "anime-manga")).containsExactly("ANILIST", "MYANIMELIST");
		assertThat(sources(ana, "screen")).containsExactly("LETTERBOXD", "TRAKT");
		assertThat(sources(ana, "gaming")).isEmpty();

		assertThat(preview(ana, "anime-manga", "MYANIMELIST", "ana")).hasStatusOk().bodyJson().satisfies(j -> {
			assertThat(j).extractingPath("$.total").isEqualTo(2);
			assertThat(j).extractingPath("$.rows[0].match").asString().isIn("NEW", "MATCHED");
			assertThat(j).extractingPath("$.rows[0].data.personalRating").isEqualTo(7);
			assertThat(j).extractingPath("$.rows[0].data.notes").isEqualTo("A medias");
			assertThat(j).extractingPath("$.rows[1].match").isEqualTo("NOT_FOUND");
			assertThat(j).extractingPath("$.rows[1].data.finishedAt").isNull();
		});
		assertThat(preview(ana, "anime-manga", "MYANIMELIST", "privada")).hasStatus(HttpStatus.NOT_FOUND);

		assertThat(preview(ana, "screen", "TRAKT", "ana")).hasStatusOk().bodyJson().satisfies(j -> {
			assertThat(j).extractingPath("$.total").isEqualTo(2);
			assertThat(j).extractingPath("$.rows[0].title").isEqualTo("Dune");
			assertThat(j).extractingPath("$.rows[0].data.trackingStatus").isEqualTo("PLANNED");
			assertThat(j).extractingPath("$.rows[1].data.personalRating").isEqualTo(8);
			assertThat(j).extractingPath("$.rows[1].data.trackingStatus").isEqualTo("WATCHING");
			assertThat(j).extractingPath("$.rows[1].data.finishedAt").isNull();
		});
		assertThat(preview(ana, "screen", "TRAKT", "privada")).hasStatus(HttpStatus.NOT_FOUND);

		assertThat(saveKey(admin, "TRAKT", "")).hasStatusOk();
		assertThat(sources(ana, "screen")).containsExactly("LETTERBOXD");
	}

	/** El anime solo se sigue, no se tiene: antes se quedaba sin emparejar al subir el XML (ADR-105). */
	@Test
	void myAnimeListFileAlsoBringsAnime() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String title = "Anime del fichero " + UUID.randomUUID().toString().substring(0, 8);
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED'
				FROM content_types t JOIN hobbies h ON h.id = t.hobby_id WHERE h.slug = 'anime-manga' AND t.code = 'ANIME'
				""").param("id", id).param("title", title).param("slug", "mal-" + id).update();
		MvcTestResult preview = post(ana, "/api/v1/me/items/import/preview", Map.of("hobby", "anime-manga", "csv",
				"<myanimelist><anime><series_title>" + title + "</series_title><my_status>Completed</my_status>"
						+ "<my_score>8</my_score></anime></myanimelist>"));
		assertThat(preview).hasStatusOk().bodyJson().extractingPath("$.matched").isEqualTo(1);
		Object data = JsonPath.read(AuthTestSupport.contentOf(preview.getResponse()), "$.rows[0].data");
		assertThat(post(ana, "/api/v1/me/items/import", Map.of("rows", List.of(Map.of("itemId", id, "data", data)))))
			.bodyJson().extractingPath("$.saved").isEqualTo(1);
	}

	/**
	 * ADR-159: el fichero de MyAnimeList se empareja por el número de cada obra, como su lista en línea,
	 * y trae lo que aún no está en el catálogo (antes solo encontraba lo que ya estaba).
	 */
	@Test
	void myAnimeListFileBringsWhatIsNotInTheCatalogYet() {
		jdbc.sql("UPDATE integrations SET active = true WHERE code = 'ANILIST'").update();
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String unknown = "Nadie la conoce " + UUID.randomUUID().toString().substring(0, 8);
		MvcTestResult preview = post(ana, "/api/v1/me/items/import/preview", Map.of("hobby", "anime-manga", "csv", """
				<?xml version="1.0" encoding="UTF-8" ?>
				<myanimelist>
				  <anime><series_animedb_id>555</series_animedb_id><series_title>En MyAnimeList</series_title>
				    <my_watched_episodes>3</my_watched_episodes><my_start_date>0000-00-00</my_start_date>
				    <my_score>7</my_score><my_status>Watching</my_status></anime>
				  <anime><series_animedb_id>777</series_animedb_id><series_title>%s</series_title>
				    <my_score>0</my_score><my_status>Completed</my_status></anime>
				</myanimelist>
				""".formatted(unknown)));
		assertThat(preview).hasStatusOk().bodyJson().satisfies(j -> {
			assertThat(j).extractingPath("$.source").isEqualTo("MAL");
			assertThat(j).extractingPath("$.total").isEqualTo(2);
			assertThat(j).extractingPath("$.rows[0].match").asString().isIn("NEW", "MATCHED");
			assertThat(j).extractingPath("$.rows[0].data.trackingStatus").isEqualTo("IN_PROGRESS");
			assertThat(j).extractingPath("$.rows[0].data.personalRating").isEqualTo(7);
			assertThat(j).extractingPath("$.rows[0].data.startedAt").isNull();
			assertThat(j).extractingPath("$.rows[1].match").isEqualTo("NOT_FOUND");
		});
		String body = AuthTestSupport.contentOf(preview.getResponse());
		Object data = JsonPath.read(body, "$.rows[0].data");
		Map<String, Object> row = "NEW".equals(JsonPath.read(body, "$.rows[0].match"))
				? Map.of("externalId", JsonPath.read(body, "$.rows[0].externalId"), "data", data)
				: Map.of("itemId", JsonPath.read(body, "$.rows[0].candidate.itemId"), "data", data);
		assertThat(post(ana, "/api/v1/me/items/import", Map.of("source", "MAL", "rows", List.of(row)))).hasStatusOk()
			.bodyJson()
			.satisfies(j -> {
				assertThat(j).extractingPath("$.saved").isEqualTo(1);
				assertThat(j).extractingPath("$.errors.length()").isEqualTo(0);
			});
		UUID series = jdbc.sql("SELECT item_id FROM external_references WHERE external_id = '930021'")
			.query(UUID.class)
			.single();
		assertThat(mvc.get().uri("/api/v1/me/items/" + series).header(HttpHeaders.AUTHORIZATION, ana.bearer())).bodyJson()
			.extractingPath("$.trackingStatus")
			.isEqualTo("IN_PROGRESS");
	}

	@Test
	void letterboxdDiary() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(preview(ana, "screen", "LETTERBOXD", "Ana")).hasStatusOk().bodyJson().satisfies(j -> {
			assertThat(j).extractingPath("$.total").isEqualTo(1);
			assertThat(j).extractingPath("$.rows[0].data.personalRating").isEqualTo(9);
			assertThat(j).extractingPath("$.rows[0].data.finishedAt").isEqualTo("2026-12-01");
		});
		assertThat(preview(ana, "screen", "LETTERBOXD", "nadie")).hasStatus(HttpStatus.NOT_FOUND);
	}

	private List<String> sources(LoggedIn who, String hobby) {
		MvcTestResult r = mvc.get()
			.uri("/api/v1/me/items/import/sources?hobby=" + hobby)
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.exchange();
		return JsonPath.read(AuthTestSupport.contentOf(r.getResponse()), "$[*].code");
	}

	private MvcTestResult preview(LoggedIn who, String hobby, String source, String username) {
		return post(who, "/api/v1/me/items/import/list-preview",
				Map.of("hobby", hobby, "source", source, "username", username));
	}

	private MvcTestResult apply(LoggedIn who, String source, MvcTestResult preview) {
		List<Map<String, Object>> rows = JsonPath.read(AuthTestSupport.contentOf(preview.getResponse()), "$.rows");
		return post(who, "/api/v1/me/items/import",
				Map.of("source", source, "toCollection", true, "rows",
						rows.stream()
							.map(r -> Map.of("externalId", r.get("externalId"), "data", r.get("data")))
							.toList()));
	}

	private MvcTestResult saveKey(LoggedIn who, String source, String key) {
		return mvc.put()
			.uri("/api/v1/admin/member-lists/" + source)
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(Map.of("apiKey", key)))
			.exchange();
	}

	private MvcTestResult post(LoggedIn who, String uri, Object body) {
		return mvc.post()
			.uri(uri)
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content(json.writeValueAsString(body))
			.exchange();
	}

}
