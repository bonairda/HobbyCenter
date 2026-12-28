package com.hobbycenter.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import javax.imageio.ImageIO;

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

/**
 * Fase 13: los seis hobbies nuevos y los conectores AniList, Scryfall, Rebrickable,
 * Open Library y TMDB contra un servidor falso que imita sus respuestas.
 */
@IntegrationTest
class ProvidersFlowTests {

	@Autowired
	LivePrices livePrices;

	static HttpServer server;

	static byte[] png;

	static final String SCRYFALL_ID = "0000579f-7b35-4ed3-b44c-db2a538066fe";

	@BeforeAll
	static void start() throws IOException {
		BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		png = out.toByteArray();
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/img/", ex -> reply(ex, 200, png, "image/png"));
		server.createContext("/anilist", ProvidersFlowTests::anilist);
		server.createContext("/scryfall/", ProvidersFlowTests::scryfall);
		server.createContext("/rebrickable/", ProvidersFlowTests::rebrickable);
		server.createContext("/ol/", ProvidersFlowTests::openLibrary);
		server.createContext("/tmdb/", ProvidersFlowTests::tmdb);
		server.createContext("/pokemon/", ProvidersFlowTests::pokemon);
		server.createContext("/ygo/", ProvidersFlowTests::ygo);
		server.createContext("/optcg/", ProvidersFlowTests::optcg);
		server.createContext("/mb/", ProvidersFlowTests::musicBrainz);
		server.createContext("/lb/", ProvidersFlowTests::listenBrainz);
		server.start();
	}

	@AfterAll
	static void stop() {
		server.stop(0);
	}

	static String base() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	@DynamicPropertySource
	static void props(DynamicPropertyRegistry registry) {
		for (String[] p : List.of(new String[] { "anilist", "/anilist" }, new String[] { "scryfall", "/scryfall" },
				new String[] { "rebrickable", "/rebrickable" }, new String[] { "openlibrary", "/ol" },
				new String[] { "tmdb", "/tmdb" }, new String[] { "tcgdex", "/pokemon" },
				new String[] { "ygoprodeck", "/ygo" }, new String[] { "optcg", "/optcg" }, new String[] { "tcgcsv", "/tcgcsv" },
				new String[] { "musicbrainz", "/mb" }, new String[] { "listenbrainz", "/lb" })) {
			registry.add("hobbycenter.integration." + p[0] + ".api-url", () -> base() + p[1]);
			registry.add("hobbycenter.integration." + p[0] + ".image-url",
					() -> base() + (p[0].equals("tmdb") ? "/img" : "/img/"));
			registry.add("hobbycenter.integration." + p[0] + ".min-interval", () -> "0ms");
		}
	}

	// --- Proveedores falsos -------------------------------------------------------------------

	static String anime() {
		return """
				{"id":21,"type":"ANIME","format":"TV","status":"RELEASING","episodes":null,"chapters":null,"volumes":null,
				 "genres":["Action","Adventure","Unknown"],"averageScore":88,"siteUrl":"https://anilist.co/anime/21","updatedAt":1700000000,
				 "title":{"romaji":"ONE PIECE","english":"One Piece","native":"ワンピース"},
				 "description":"Gold Roger was known as the <i>Pirate King</i>.<br><br>Luffy sets sail.",
				 "startDate":{"year":1999,"month":10,"day":20},"coverImage":{"extraLarge":"%1$s/img/op.jpg","large":"%1$s/img/op-l.jpg"},
				 "bannerImage":"%1$s/img/op-banner.jpg","studios":{"nodes":[{"name":"Toei Animation"}]},"staff":{"edges":[]}}
				""".formatted(base());
	}

	static String manga() {
		return """
				{"id":30013,"type":"MANGA","format":"MANGA","countryOfOrigin":"JP","status":"RELEASING","chapters":null,"volumes":110,
				 "genres":["Comedy"],"averageScore":92,"siteUrl":"https://anilist.co/manga/30013","updatedAt":1700000000,
				 "title":{"romaji":"ONE PIECE","english":null,"native":"ワンピース"},"description":"Manga.",
				 "startDate":{"year":1997,"month":7,"day":22},"coverImage":{"extraLarge":"%1$s/img/opm.jpg"},"bannerImage":null,
				 "studios":{"nodes":[]},"staff":{"edges":[{"role":"Story & Art","node":{"name":{"full":"Eiichiro Oda"}}}]}}
				""".formatted(base());
	}

	/** MusicBrainz y ListenBrainz (ADR-234): el catálogo entero, sus ediciones y sus códigos de barras. */
	private void music(LoggedIn admin, LoggedIn user) {
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/MUSICBRAINZ", "{\"active\":true}")).hasStatusOk();
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/MUSICBRAINZ/test", null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(user, "GET", "/api/v1/integrations/MUSICBRAINZ/search?q=radiohead ok", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$[0].title").isEqualTo("OK Computer");
				assertThat(json).extractingPath("$[0].year").isEqualTo(1997);
			});
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/MUSICBRAINZ/jobs", "{\"type\":\"FULL\",\"all\":true}"))
			.hasStatus2xxSuccessful();
		org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
				send(admin, "GET", "/api/v1/admin/integrations/MUSICBRAINZ/jobs", null)).bodyJson()
			.extractingPath("$[0].status").isEqualTo("SUCCEEDED"));
		// El single de la lista no entra: solo discos y EP
		assertThat(jdbc.sql("SELECT count(*) FROM items i JOIN content_types t ON t.id = i.content_type_id WHERE t.code = 'ALBUM'")
			.query(Long.class).single()).isEqualTo(1);
		String album = jdbc.sql("SELECT item_id FROM external_references WHERE external_id = :id").param("id", ALBUM)
			.query(UUID.class).single().toString();
		assertThat(send(user, "GET", "/api/v1/items/" + album, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.hobby").isEqualTo("music");
			assertThat(json).extractingPath("$.releaseDate").isEqualTo("1997-05-21");
			assertThat(json).extractingPath("$.attributes.artists").asArray().containsExactly("Radiohead");
			assertThat(json).extractingPath("$.attributes.genres").asArray().containsExactly("ALTERNATIVE", "ROCK", "EXPERIMENTAL");
			assertThat(json).extractingPath("$.attributes.styles").asArray().containsExactly("Alternative rock", "Art rock");
			assertThat(json).extractingPath("$.attributes.formats").asArray().containsExactly("CD", "DIGITAL", "VINYL");
			assertThat(json).extractingPath("$.attributes.kind").isEqualTo("STUDIO");
			assertThat(json).extractingPath("$.attributes.labels").asArray().containsExactly("Parlophone");
			assertThat(json).extractingPath("$.attributes.countries").asArray().containsExactly("GB");
			assertThat(json).extractingPath("$.attributes.languages").asArray().containsExactly("EN");
			assertThat(json).extractingPath("$.attributes.tracks").isEqualTo(12);
			assertThat(json).extractingPath("$.coverUrl").isNotNull();
		});
		// El vinilo se encuentra por su código, con o sin el cero de delante, y se elige como edición
		assertThat(send(user, "GET", "/api/v1/items/scan/code?hobby=music&code=634904086817", null)).bodyJson()
			.extractingPath("$[*].id").asArray().containsExactly(album);
		assertThat(jdbc.sql("SELECT label FROM item_editions WHERE item_id = :id ORDER BY label")
			.param("id", UUID.fromString(album)).query(String.class).list())
			.containsExactly("2×LP · 2017 · GB · XL Recordings · blue vinyl", "CD · 1997 · JP · Parlophone");
	}

	/** Como deja la migración V94 lo importado antes: sin origen y sin huella, para pedirlo otra vez (ADR-138). */
	private void originComesBackWithTheNextSync(LoggedIn admin, LoggedIn user, String manga) {
		jdbc.sql("UPDATE items SET attributes = attributes - 'origin' WHERE id = :id").param("id", UUID.fromString(manga)).update();
		jdbc.sql("UPDATE external_references SET checksum = NULL WHERE item_id = :id").param("id", UUID.fromString(manga)).update();
		jdbc.sql("UPDATE integrations SET last_sync_at = NULL WHERE code = 'ANILIST'").update();
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/ANILIST/jobs", "{\"type\":\"INCREMENTAL\"}"))
			.hasStatus2xxSuccessful();
		org.awaitility.Awaitility.await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(
				send(user, "GET", "/api/v1/items?hobby=anime-manga&type=MANGA&attr=origin:MANGA", null)).bodyJson()
			.extractingPath("$.content[*].id").asArray().contains(manga));
	}

	static void anilist(HttpExchange ex) throws IOException {
		String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		String media;
		if (body.contains("search:")) {
			media = "[{\"id\":21,\"type\":\"ANIME\",\"format\":\"TV\",\"title\":{\"romaji\":\"ONE PIECE\",\"english\":\"One Piece\"},"
					+ "\"startDate\":{\"year\":1999},\"coverImage\":{\"large\":\"" + base() + "/img/op-l.jpg\"}}]";
		}
		else if (body.contains("id_in")) {
			StringBuilder sb = new StringBuilder("[");
			if (body.contains("21")) {
				sb.append(anime());
			}
			if (body.contains("30013")) {
				sb.append(sb.length() > 1 ? "," : "").append(manga());
			}
			media = sb.append("]").toString();
		}
		else {
			media = "[{\"id\":1}]";
		}
		reply(ex, 200, "{\"data\":{\"Page\":{\"media\":" + media + "}}}");
	}

	static void scryfall(HttpExchange ex) throws IOException {
		String card = """
				{"id":"%2$s","name":"Delver of Secrets // Insectile Aberration","released_at":"2011-09-30",
				 "set":"isd","set_name":"Innistrad","collector_number":"51","rarity":"common","artist":"Matt Stewart",
				 "type_line":"Creature — Human Wizard // Creature — Human Insect","scryfall_uri":"https://scryfall.com/card/isd/51",
				 "card_faces":[{"mana_cost":"{U}","oracle_text":"Look at the top card.","colors":["U"],
				                "image_uris":{"normal":"%1$s/img/delver-n.jpg","large":"%1$s/img/delver.jpg"}},
				               {"mana_cost":"","oracle_text":"Flying","colors":["U"]}]}
				""".formatted(base(), SCRYFALL_ID);
		String path = ex.getRequestURI().getPath();
		if (path.endsWith("/cards/search") && ex.getRequestURI().getRawQuery().contains("zzz")) {
			reply(ex, 404, "{\"object\":\"error\",\"code\":\"not_found\"}");
		}
		else if (path.endsWith("/cards/search") || path.endsWith("/cards/collection")) {
			reply(ex, 200, "{\"data\":[" + card + "],\"has_more\":false}");
		}
		else {
			reply(ex, 200, "{\"data\":[]}");
		}
	}

	static void rebrickable(HttpExchange ex) throws IOException {
		if (!"key lego-key".equals(ex.getRequestHeaders().getFirst("Authorization"))) {
			reply(ex, 401, "{\"detail\":\"Invalid token.\"}");
			return;
		}
		String set = """
				{"set_num":"75192-1","name":"Millennium Falcon","year":2017,"theme_id":171,"num_parts":7541,
				 "set_img_url":"%s/img/75192-1.jpg","set_url":"https://rebrickable.com/sets/75192-1/","last_modified_dt":"2024-01-02T10:00:00.000Z"}
				""".formatted(base());
		String path = ex.getRequestURI().getPath();
		if (path.contains("/themes/")) {
			reply(ex, 200, "{\"results\":[{\"id\":158,\"parent_id\":null,\"name\":\"Star Wars\"},"
					+ "{\"id\":171,\"parent_id\":158,\"name\":\"Ultimate Collector Series\"}]}");
		}
		else if (path.endsWith("/sets/75192-1/")) {
			reply(ex, 200, set);
		}
		else if (path.endsWith("/sets/")) {
			reply(ex, 200, "{\"next\":null,\"results\":[" + set + "]}");
		}
		else {
			reply(ex, 404, "{\"detail\":\"Not found.\"}");
		}
	}

	static void openLibrary(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();
		String query = java.net.URLDecoder.decode(ex.getRequestURI().getRawQuery() == null ? "" : ex.getRequestURI().getRawQuery(),
				StandardCharsets.UTF_8);
		if (path.endsWith("/search.json") && query.contains("fields=key,editions")) {
			reply(ex, 200, """
					{"docs":[{"key":"/works/OL27448W","editions":{"docs":[{"title":"El Señor de los Anillos (edición ilustrada)","language":["spa"]}]}}]}
					""");
		}
		else if (path.endsWith("/search.json")) {
			reply(ex, 200, """
					{"docs":[{"key":"/works/OL27448W","title":"The Lord of the Rings","author_name":["J.R.R. Tolkien"],
					  "first_publish_year":1954,"cover_i":14625765,"number_of_pages_median":1193,
					  "isbn":["0618640150","9780618640157","9788445071793"],"publisher":["Houghton Mifflin"]}]}
					""");
		}
		else if (path.endsWith("/works/OL27448W.json")) {
			reply(ex, 200, "{\"title\":\"The Lord of the Rings\",\"description\":{\"type\":\"/type/text\",\"value\":\"One Ring to rule them all.\"}}");
		}
		else if (path.endsWith("/trending/monthly.json")) {
			reply(ex, 200, "{\"works\":[{\"key\":\"/works/OL27448W\"}]}");
		}
		else {
			reply(ex, 404, "{}");
		}
	}

	static final String ALBUM = "b1392450-e666-3926-a536-22c65f834433";

	static final String SINGLE = "0a0a0a0a-0000-4000-8000-00000000000a";

	static final String ARTIST = "a74b1b7f-71a5-4011-9441-d0b5e4122711";

	/** La primera vez contesta que está ocupado, como hace a menudo. */
	static final java.util.concurrent.atomic.AtomicBoolean MB_BUSY = new java.util.concurrent.atomic.AtomicBoolean(true);

	static void musicBrainz(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();
		String query = ex.getRequestURI().getQuery();
		if (MB_BUSY.getAndSet(false)) {
			reply(ex, 503, "{\"error\":\"The MusicBrainz web server is currently busy. Please try again later.\"}");
		}
		else if (path.endsWith("/release-group")) {
			reply(ex, 200, """
					{"release-groups":[{"id":"%s","title":"OK Computer","first-release-date":"1997-05-21","primary-type":"Album",
					  "artist-credit":[{"name":"Radiohead","joinphrase":"","artist":{"name":"Radiohead"}}]}]}
					""".formatted(ALBUM));
		}
		else if (path.endsWith("/artist")) {
			reply(ex, 200, query.contains("offset=0&") ? "{\"artists\":[{\"id\":\"" + ARTIST + "\"}]}" : "{\"artists\":[]}");
		}
		else if (path.endsWith("/release") && query.contains(SINGLE)) {
			reply(ex, 200, "{\"releases\":[{\"status\":\"Official\",\"release-group\":{\"title\":\"Creep\",\"primary-type\":\"Single\"}}]}");
		}
		else if (path.endsWith("/release") && query.contains(ALBUM)) {
			String group = """
					"release-group":{"title":"OK Computer","primary-type":"Album","secondary-types":[],"first-release-date":"1997-05-21",
					 "genres":[{"name":"electronic","count":2},{"name":"alternative rock","count":28},{"name":"art rock","count":15}],
					 "artist-credit":[{"name":"Radiohead","joinphrase":"","artist":{"name":"Radiohead","country":"GB"}}]}
					""";
			reply(ex, 200, """
					{"release-count":4,"releases":[
					 {"status":"Official","date":"2017-06-23","country":"GB","barcode":"0634904086817","disambiguation":"blue vinyl",
					  "text-representation":{"language":"eng"},"label-info":[{"label":{"name":"XL Recordings"}}],
					  "media":[{"format":"12\\" Vinyl","track-count":6},{"format":"12\\" Vinyl","track-count":6}],%1$s},
					 {"status":"Official","date":"1997-05-21","country":"JP","barcode":"4988006729254","disambiguation":"",
					  "text-representation":{"language":"eng"},"label-info":[{"label":{"name":"Parlophone"}}],
					  "media":[{"format":"CD","track-count":12}],%1$s},
					 {"status":"Official","date":"2016-04-01","country":"XW","barcode":"634904078164","disambiguation":"",
					  "text-representation":{"language":"eng"},"label-info":[],"media":[{"format":"Digital Media","track-count":12}],%1$s},
					 {"status":"Bootleg","date":"1996","country":"IT","barcode":"","disambiguation":"","label-info":[],
					  "media":[{"format":"Cassette","track-count":9}],%1$s}]}
					""".formatted(group));
		}
		else {
			reply(ex, 200, "{\"releases\":[]}");
		}
	}

	static void listenBrainz(HttpExchange ex) throws IOException {
		String path = ex.getRequestURI().getPath();
		boolean first = String.valueOf(ex.getRequestURI().getQuery()).contains("offset=0");
		if (path.endsWith("/stats/sitewide/release-groups")) {
			reply(ex, 200, "{\"payload\":{\"release_groups\":["
					+ (first ? "{\"release_group_mbid\":\"" + SINGLE + "\"},{\"release_group_mbid\":null}" : "") + "]}}");
		}
		else if (path.endsWith("/stats/sitewide/artists")) {
			reply(ex, 200, "{\"payload\":{\"artists\":[" + (first ? "{\"artist_mbid\":\"" + ARTIST + "\"}" : "") + "]}}");
		}
		else if (path.contains("/top-release-groups-for-artist/")) {
			reply(ex, 200, "[{\"release_group_mbid\":\"" + ALBUM + "\",\"release_group\":{\"type\":\"Album\"}},"
					+ "{\"release_group_mbid\":\"0b0b0b0b-0000-4000-8000-00000000000b\",\"release_group\":{\"type\":\"Single\"}}]");
		}
		else if (path.endsWith("/popularity/release-group")) {
			reply(ex, 200, "[{\"release_group_mbid\":\"" + ALBUM + "\",\"total_listen_count\":90},"
					+ "{\"release_group_mbid\":\"" + SINGLE + "\",\"total_listen_count\":5}]");
		}
		else {
			reply(ex, 200, "[{\"artist_mbid\":\"" + ARTIST + "\",\"total_listen_count\":7}]");
		}
	}

	static void tmdb(HttpExchange ex) throws IOException {
		if (!"Bearer tmdb-token".equals(ex.getRequestHeaders().getFirst("Authorization"))) {
			reply(ex, 401, "{\"status_message\":\"Invalid API key\"}");
			return;
		}
		String path = ex.getRequestURI().getPath();
		if (path.endsWith("/search/multi")) {
			reply(ex, 200, """
					{"results":[{"media_type":"tv","id":1396,"name":"Breaking Bad","first_air_date":"2008-01-20","poster_path":"/bb.jpg"},
					            {"media_type":"person","id":17419,"name":"Bryan Cranston"},
					            {"media_type":"movie","id":603,"title":"Matrix","release_date":"1999-03-30","poster_path":"/mx.jpg"}]}
					""");
		}
		else if (path.endsWith("/tv/1396")) {
			reply(ex, 200, """
					{"id":1396,"name":"Breaking Bad","original_name":"Breaking Bad","first_air_date":"2008-01-20",
					 "overview":"Un profesor de química...","status":"Ended","number_of_seasons":5,"number_of_episodes":62,
					 "genres":[{"id":18,"name":"Drama"},{"id":80,"name":"Crimen"}],"vote_average":8.9,"vote_count":15000,
					 "created_by":[{"name":"Vince Gilligan"}],"networks":[{"name":"AMC"}],
					 "poster_path":"/bb.jpg","backdrop_path":"/bb-back.jpg","homepage":""}
					""");
		}
		else if (path.endsWith("/movie/603")) {
			reply(ex, 200, """
					{"id":603,"title":"Matrix","original_title":"The Matrix","release_date":"1999-03-30","runtime":136,
					 "overview":"Neo...","genres":[{"id":28},{"id":878}],"vote_average":8.2,"vote_count":20000,
					 "credits":{"crew":[{"job":"Producer","name":"Joel Silver"},{"job":"Director","name":"Lana Wachowski"}]},
					 "poster_path":"/mx.jpg","backdrop_path":null,"original_language":"en",
					 "translations":{"translations":[{"iso_639_1":"es","iso_3166_1":"MX","data":{"title":"Matrix (MX)"}},
					                                 {"iso_639_1":"es","iso_3166_1":"ES","data":{"title":"Matrix"}},
					                                 {"iso_639_1":"en","iso_3166_1":"US","data":{"title":"","overview":"Neo learns the truth."}}]}}
					""");
		}
		else {
			reply(ex, 200, "{\"results\":[]}");
		}
	}

	static volatile String cardmarketTrend = "180.5";

	/** TCGdex: colecciones, una carta en dos idiomas y la serie digital, que no se importa. */
	static void pokemon(HttpExchange ex) throws IOException {
		String uri = java.net.URLDecoder.decode(ex.getRequestURI().toString(), StandardCharsets.UTF_8).replaceFirst("^/pokemon", "");
		String brief = "{\"id\":\"gym2-002\",\"localId\":\"002\",\"name\":\"Blaine's Charizard\",\"image\":\"" + base() + "/img/gym2-002\"}";
		String digital = "{\"id\":\"A1-036\",\"localId\":\"036\",\"name\":\"Charizard\",\"image\":\"" + base() + "/img/a1\"}";
		String noImage = "{\"id\":\"new1-1\",\"localId\":\"1\",\"name\":\"Charizard nuevo\"}";
		if (uri.startsWith("/en/series/tcgp")) {
			reply(ex, 200, "{\"sets\":[{\"id\":\"A1\"}]}");
		}
		else if (uri.startsWith("/en/sets/gym2")) {
			reply(ex, 200, "{\"id\":\"gym2\",\"name\":\"Gym Challenge\",\"releaseDate\":\"2000-10-16\",\"abbreviation\":{\"official\":\"G2\"},\"cards\":["
					+ brief + "]}");
		}
		else if (uri.startsWith("/en/sets?abbreviation.official=eq:G2")) {
			reply(ex, 200, "[{\"id\":\"gym2\"}]");
		}
		else if (uri.startsWith("/en/sets?sort")) {
			reply(ex, 200, "[{\"id\":\"new1\",\"name\":\"Nueva\",\"cardCount\":{\"official\":1}},{\"id\":\"A1\",\"name\":\"Genetic Apex\",\"cardCount\":{\"official\":226}},"
					+ "{\"id\":\"gym2\",\"name\":\"Gym Challenge\",\"cardCount\":{\"official\":132}}]");
		}
		else if (uri.equals("/en/cards/gym2-002")) {
			reply(ex, 200, """
					{"id":"gym2-002","localId":"002","name":"Blaine's Charizard","category":"Pokemon","stage":"Stage2","types":["Fire"],
					 "illustrator":"Ken Sugimori","rarity":"Holo Rare","description":"Fire.",
					 "pricing":{"cardmarket":{"unit":"EUR","trend":%s,"low":20}},"image":"%s/img/gym2-002",
					 "set":{"id":"gym2","name":"Gym Challenge"},"updated":"2026-08-20T01:44:01+01:00"}
					""".formatted(cardmarketTrend, base()));
		}
		else if (uri.equals("/es/cards/gym2-002")) {
			reply(ex, 200, "{\"id\":\"gym2-002\",\"name\":\"Charizard de Blaine\"}");
		}
		else if (uri.equals("/en/cards") || uri.equals("/en/cards?name=like:charizard")) {
			reply(ex, 200, "[" + noImage + "," + digital + "," + brief + "]");
		}
		else if (uri.contains("?")) {
			reply(ex, 200, "[]");
		}
		else {
			reply(ex, 404, "{}");
		}
	}

	/** OPTCG API da el catálogo entero en tres respuestas. */
	static void optcg(HttpExchange ex) throws IOException {
		String card = """
				{"card_set_id":"OP01-024","card_name":"%s","set_name":"Romance Dawn","set_id":"OP-01","rarity":"SR",
				 "card_color":"Red","card_type":"Character","card_cost":"2","card_power":"3000","counter_amount":%s,
				 "attribute":"Strike","sub_types":"Supernovas %sStraw Hat Crew","card_text":"[DON!! x2]","life":"NULL",
				 "market_price":%s,"card_image_id":"%s","card_image":"%s/img/op.jpg"}""";
		String uri = ex.getRequestURI().getPath();
		reply(ex, 200, uri.endsWith("/allSetCards/")
				? "[" + card.formatted("Monkey.D.Luffy (024)", "1000", "", "2.5", "OP01-024", base()) + ","
						+ card.formatted("Monkey.D.Luffy (024) (Parallel)", "1000", "/ ", "40", "OP01-024_p1", base()) + "]"
				: "[]");
	}

	static String ygoCard(int id, String name) {
		return "{\"id\":" + id + ",\"name\":\"" + name + "\",\"type\":\"Spell Card\",\"desc\":\"x\",\"race\":\"Normal\","
				+ "\"card_images\":[{\"image_url\":\"" + base() + "/img/bulk.jpg\"}]}";
	}

	static void ygo(HttpExchange ex) throws IOException {
		// Al traer cartas se pide también su fecha (misc=yes)
		String query = String.valueOf(ex.getRequestURI().getRawQuery()).replaceFirst("^misc=yes&", "");
		if (query.contains("offset=") && query.contains("num=500")) {
			// Catálogo entero: 620 cartas en dos páginas
			int offset = Integer.parseInt(query.replaceAll(".*offset=(\\d+).*", "$1"));
			String cards = java.util.stream.IntStream.range(offset, Math.min(620, offset + 500))
				.mapToObj(i -> ygoCard(90_000_000 + i, "Bulk card " + i))
				.collect(java.util.stream.Collectors.joining(","));
			reply(ex, 200, "{\"data\":[" + cards + "]}");
			return;
		}
		if (query.startsWith("id=") && query.contains("90000")) {
			reply(ex, 200, "{\"data\":[" + java.util.Arrays.stream(query.substring(3).split(","))
				.filter(id -> id.startsWith("90000"))
				.map(id -> ygoCard(Integer.parseInt(id), "Bulk card " + (Integer.parseInt(id) - 90_000_000)))
				.collect(java.util.stream.Collectors.joining(",")) + "]}");
			return;
		}
		if (query.contains("fname=zzz")) {
			reply(ex, 400, "{\"error\":\"No card matching your query was found in the database.\"}");
			return;
		}
		reply(ex, 200, """
				{"data":[{"id":46986414,"name":"Dark Magician","type":"Normal Monster","desc":"The ultimate wizard.","race":"Spellcaster",
				  "atk":2500,"def":2100,"level":7,"attribute":"DARK","ygoprodeck_url":"https://ygoprodeck.com/card/dark-magician-4003",
				  "misc_info":[{"tcg_date":"2002-03-08","ocg_date":"1999-02-04"}],
				  "card_images":[{"image_url":"%1$s/img/46986414.jpg","image_url_small":"%1$s/img/46986414-s.jpg"}]}]}
				""".formatted(base()));
	}

	static void reply(HttpExchange ex, int status, String json) throws IOException {
		reply(ex, status, json.getBytes(StandardCharsets.UTF_8), "application/json");
	}

	static void reply(HttpExchange ex, int status, byte[] body, String type) throws IOException {
		ex.getRequestBody().readAllBytes();
		ex.getResponseHeaders().set("Content-Type", type);
		ex.sendResponseHeaders(status, body.length);
		try (OutputStream os = ex.getResponseBody()) {
			os.write(body);
		}
	}

	// --- Test ---------------------------------------------------------------------------------

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void newHobbiesAndProviders() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();

		// Los seis hobbies nuevos están activos, con sus tipos y estados
		assertThat(send(null, "GET", "/api/v1/hobbies", null)).bodyJson()
			.extractingPath("$[*].slug")
			.asArray()
			.contains("gaming", "anime-manga", "tcg", "lego", "books", "screen", "music", "warhammer");
		assertThat(send(null, "GET", "/api/v1/hobbies/warhammer", null)).bodyJson()
			.extractingPath("$.contentTypes[*].code")
			.asArray()
			.containsExactly("KIT");
		assertThat(send(null, "GET", "/api/v1/hobbies/screen", null)).bodyJson()
			.extractingPath("$.contentTypes[*].code")
			.asArray()
			.containsExactly("MOVIE", "SERIES");

		// Las integraciones sin credenciales se pueden activar sin guardarlas
		assertThat(send(admin, "GET", "/api/v1/admin/integrations", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[*].code").asArray()
				.contains("IGDB", "ANILIST", "SCRYFALL", "REBRICKABLE", "OPENLIBRARY", "TMDB");
			assertThat(json).extractingPath("$[?(@.code == 'ANILIST')].hasCredentials").asArray().containsExactly(true);
			assertThat(json).extractingPath("$[?(@.code == 'TMDB')].hasCredentials").asArray().containsExactly(false);
		});
		for (String code : List.of("ANILIST", "SCRYFALL", "OPENLIBRARY")) {
			assertThat(send(admin, "PUT", "/api/v1/admin/integrations/" + code, "{\"active\":true}")).as(code).hasStatusOk();
			assertThat(send(admin, "POST", "/api/v1/admin/integrations/" + code + "/test", null)).as(code)
				.hasStatus(HttpStatus.NO_CONTENT);
		}
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/REBRICKABLE", "{\"active\":true}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/REBRICKABLE",
				"{\"active\":true,\"credentials\":{\"apiKey\":\"wrong\"}}")).hasStatusOk();
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/REBRICKABLE/test", null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/REBRICKABLE",
				"{\"active\":true,\"credentials\":{\"apiKey\":\"lego-key\"}}")).hasStatusOk();
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/TMDB",
				"{\"active\":true,\"credentials\":{\"accessToken\":\"tmdb-token\"}}")).hasStatusOk();

		// AniList: anime y manga (mismo proveedor, dos tipos)
		assertThat(send(ana, "GET", "/api/v1/integrations/ANILIST/search?q=piece", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].title").isEqualTo("One Piece");
			assertThat(json).extractingPath("$[0].year").isEqualTo(1999);
		});
		String anime = imported(ana, "ANILIST", "21");
		assertThat(send(ana, "GET", "/api/v1/items/" + anime, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.hobby").isEqualTo("anime-manga");
			assertThat(json).extractingPath("$.contentType").isEqualTo("ANIME");
			assertThat(json).extractingPath("$.releaseDate").isEqualTo("1999-10-20");
			assertThat(json).extractingPath("$.attributes.genres").asArray().containsExactly("ACTION", "ADVENTURE");
			assertThat(json).extractingPath("$.attributes.studio").isEqualTo("Toei Animation");
			assertThat(json).extractingPath("$.attributes.format").isEqualTo("TV");
			assertThat(json).extractingPath("$.attributes.score").isEqualTo(88);
			assertThat(json).extractingPath("$.description").asString().contains("Pirate King").doesNotContain("<i>");
			assertThat(json).extractingPath("$.coverUrl").isNotNull();
		});
		String manga = imported(ana, "ANILIST", "30013");
		assertThat(send(ana, "GET", "/api/v1/items/" + manga, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.contentType").isEqualTo("MANGA");
			assertThat(json).extractingPath("$.title").isEqualTo("ONE PIECE");
			assertThat(json).extractingPath("$.attributes.author").isEqualTo("Eiichiro Oda");
			assertThat(json).extractingPath("$.attributes.volumes").isEqualTo(110);
			assertThat(json).extractingPath("$.attributes.origin").isEqualTo("MANGA");
		});
		originComesBackWithTheNextSync(admin, ana, manga);

		// Scryfall: carta de dos caras
		assertThat(send(ana, "GET", "/api/v1/integrations/SCRYFALL/search?q=zzz", null)).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();
		String card = imported(ana, "SCRYFALL", SCRYFALL_ID);
		assertThat(send(ana, "GET", "/api/v1/items/" + card, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.hobby").isEqualTo("tcg");
			assertThat(json).extractingPath("$.attributes.game").isEqualTo("MAGIC");
			assertThat(json).extractingPath("$.attributes.setCode").isEqualTo("ISD");
			assertThat(json).extractingPath("$.attributes.rarity").isEqualTo("COMMON");
			assertThat(json).extractingPath("$.attributes.colors").asArray().containsExactly("U");
			assertThat(json).extractingPath("$.attributes.manaCost").isEqualTo("{U}");
			assertThat(json).extractingPath("$.description").asString().contains("Flying");
		});

		// Rebrickable: tema con su tema padre
		String set = imported(ana, "REBRICKABLE", "75192-1");
		assertThat(send(ana, "GET", "/api/v1/items/" + set, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.hobby").isEqualTo("lego");
			assertThat(json).extractingPath("$.attributes.theme").isEqualTo("Star Wars");
			assertThat(json).extractingPath("$.attributes.subtheme").isEqualTo("Ultimate Collector Series");
			assertThat(json).extractingPath("$.attributes.pieces").isEqualTo(7541);
			assertThat(json).extractingPath("$.attributes.year").isEqualTo("2017");
		});

		// Open Library: obra con autores, ISBN-13 y sinopsis
		String book = imported(ana, "OPENLIBRARY", "OL27448W");
		assertThat(send(ana, "GET", "/api/v1/items/" + book, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.hobby").isEqualTo("books");
			assertThat(json).extractingPath("$.attributes.authors").asArray().containsExactly("J.R.R. Tolkien");
			assertThat(json).extractingPath("$.attributes.isbn").isEqualTo("9780618640157");
			assertThat(json).extractingPath("$.attributes.pages").isEqualTo(1193);
			assertThat(json).extractingPath("$.description").isEqualTo("One Ring to rule them all.");
			// El título en español es el de su edición en español, sin lo que lleve entre paréntesis (ADR-233)
			assertThat(json).extractingPath("$.title").isEqualTo("El Señor de los Anillos");
		});
		// Se encuentra con el ISBN de cualquiera de sus ediciones
		assertThat(send(ana, "GET", "/api/v1/items/scan/code?hobby=books&code=9788445071793", null)).bodyJson()
			.extractingPath("$[*].id").asArray().containsExactly(book);
		music(admin, ana);

		// TMDB: series y películas con id prefijado; la búsqueda ignora personas
		assertThat(send(ana, "GET", "/api/v1/integrations/TMDB/search?q=breaking", null)).bodyJson()
			.extractingPath("$[*].externalId")
			.asArray()
			.containsExactly("tv:1396", "movie:603");
		String series = imported(ana, "TMDB", "tv:1396");
		assertThat(send(ana, "GET", "/api/v1/items/" + series, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.hobby").isEqualTo("screen");
			assertThat(json).extractingPath("$.contentType").isEqualTo("SERIES");
			assertThat(json).extractingPath("$.attributes.status").isEqualTo("ENDED");
			assertThat(json).extractingPath("$.attributes.genres").asArray().containsExactly("DRAMA", "CRIME");
			assertThat(json).extractingPath("$.attributes.rating").isEqualTo(89);
			assertThat(json).extractingPath("$.attributes.network").isEqualTo("AMC");
			assertThat(json).extractingPath("$.images").asArray().hasSize(1);
		});
		String movie = imported(ana, "TMDB", "movie:603");
		assertThat(send(ana, "GET", "/api/v1/items/" + movie, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.contentType").isEqualTo("MOVIE");
			assertThat(json).extractingPath("$.attributes.director").isEqualTo("Lana Wachowski");
			assertThat(json).extractingPath("$.attributes.genres").asArray().containsExactly("ACTION", "SCI_FI");
		});
		assertThat(send(ana, "POST", "/api/v1/items/import/TMDB/person:17419", null)).hasStatus(HttpStatus.NOT_FOUND);
		// Títulos localizados: español de España y, sin traducción inglesa, el original
		assertThat(mvc.get().uri("/api/v1/items/" + movie).header(HttpHeaders.ACCEPT_LANGUAGE, "en").exchange()).bodyJson()
			.extractingPath("$.title")
			.isEqualTo("The Matrix");
		assertThat(jdbc.sql("SELECT title_i18n ->> 'es' FROM items WHERE id = :id")
			.param("id", java.util.UUID.fromString(movie))
			.query(String.class)
			.single()).isEqualTo("Matrix");
		// Sinopsis por idioma: la pedida (español) y la de la traducción inglesa
		assertThat(send(ana, "GET", "/api/v1/items/" + movie, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.descriptionI18n.es").isEqualTo("Neo...");
			assertThat(json).extractingPath("$.descriptionI18n.en").isEqualTo("Neo learns the truth.");
		});

		// Pokémon TCG y YGOPRODeck: mismo tipo CARD, sin credenciales
		for (String code : List.of("TCGDEX", "YGOPRODECK")) {
			assertThat(send(admin, "PUT", "/api/v1/admin/integrations/" + code, "{\"active\":true}")).as(code).hasStatusOk();
		}
		assertThat(send(ana, "GET", "/api/v1/integrations?hobby=tcg", null)).bodyJson()
			.extractingPath("$[*].code")
			.asArray()
			.contains("SCRYFALL", "TCGDEX", "YGOPRODECK");
		assertThat(send(ana, "GET", "/api/v1/integrations/TCGDEX/search?q=charizard", null)).bodyJson()
			.extractingPath("$[*].externalId")
			.asArray()
			.containsExactly("new1-1", "gym2-002");
		String pokemon = imported(ana, "TCGDEX", "gym2-002");
		assertThat(jdbc.sql("SELECT title_i18n ->> 'es' FROM items WHERE id = :id")
			.param("id", java.util.UUID.fromString(pokemon))
			.query(String.class)
			.single()).isEqualTo("Charizard de Blaine");
		assertThat(send(ana, "GET", "/api/v1/items/" + pokemon, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.hobby").isEqualTo("tcg");
			assertThat(json).extractingPath("$.releaseDate").isEqualTo("2000-10-16");
			assertThat(json).extractingPath("$.attributes.game").isEqualTo("POKEMON");
			assertThat(json).extractingPath("$.attributes.setCode").isEqualTo("G2");
			assertThat(json).extractingPath("$.attributes.collectorNumber").isEqualTo("2");
			assertThat(json).extractingPath("$.attributes.rarity").isEqualTo("RARE");
			assertThat(json).extractingPath("$.attributes.cardType").isEqualTo("Pokémon — Stage 2 · Fire");
			assertThat(json).extractingPath("$.attributes.rarityDetail").isEqualTo("Holo Rare");
			assertThat(json).extractingPath("$.attributes.marketPrice.amount").isEqualTo(18050);
			assertThat(json).extractingPath("$.attributes.marketPriceLow.amount").isEqualTo(2000);
		});
		priceIsRefreshedOnceADay(ana, pokemon);
		ownedCardsAreRefreshedEveryNight(ana, pokemon);
		assertThat(send(ana, "GET", "/api/v1/integrations/YGOPRODECK/search?q=zzz", null)).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();
		String ygo = imported(ana, "YGOPRODECK", "46986414");
		assertThat(send(ana, "GET", "/api/v1/items/" + ygo, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.attributes.game").isEqualTo("YUGIOH");
			assertThat(json).extractingPath("$.attributes.cardType")
				.isEqualTo("Normal Monster — Spellcaster · ★7 · DARK · ATK 2500 / DEF 2100");
			assertThat(json).extractingPath("$.description").isEqualTo("The ultimate wizard.");
			// Para los filtros (ADR-139)
			assertThat(json).extractingPath("$.attributes.year").isEqualTo("2002");
			assertThat(json).extractingPath("$.attributes.category").asArray().containsExactly("MONSTER");
			assertThat(json).extractingPath("$.attributes.ygoAttribute").isEqualTo("DARK");
			assertThat(json).extractingPath("$.attributes.level").isEqualTo("7");
			assertThat(json).extractingPath("$.attributes.power").isEqualTo(2500);
		});
		onePieceCards(ana);

		// Seguimiento con los estados de cada hobby
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + set, "{\"inCollection\":true,\"trackingStatus\":\"BUILDING\"}"))
			.hasStatusOk();
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + book, "{\"inCollection\":true,\"trackingStatus\":\"BUILDING\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
	}

	/** Al abrir una carta, su precio se pide otra vez si lleva más de un día sin mirarse (ADR-174). */
	private void priceIsRefreshedOnceADay(LoggedIn user, String card) {
		String uri = "/api/v1/items/" + card + "/price-refresh";
		cardmarketTrend = "199.99";
		assertThat(send(user, "POST", uri, null)).bodyJson().extractingPath("$.updated").isEqualTo(false);
		jdbc.sql("UPDATE external_references SET last_synced_at = now() - interval '2 days' WHERE item_id = :id")
			.param("id", UUID.fromString(card))
			.update();
		assertThat(send(user, "POST", uri, null)).bodyJson().extractingPath("$.updated").isEqualTo(true);
		assertThat(send(user, "GET", "/api/v1/items/" + card, null)).bodyJson()
			.extractingPath("$.attributes.marketPrice.amount")
			.isEqualTo(19999);
		// Algo que no viene de una fuente con precios no hace nada
		assertThat(send(user, "POST", "/api/v1/items/" + UUID.randomUUID() + "/price-refresh", null)).bodyJson()
			.extractingPath("$.updated")
			.isEqualTo(false);
	}

	/** De noche se miran las cartas de las colecciones, una vez, y queda apuntado el valor del día (ADR-181). */
	private void ownedCardsAreRefreshedEveryNight(LoggedIn user, String card) {
		UUID id = UUID.fromString(card);
		cardmarketTrend = "250.00";
		assertThat(livePrices.refresh(List.of(id), java.time.Instant.now().minus(Duration.ofHours(1)))).isZero();
		assertThat(livePrices.refresh(List.of(id, UUID.randomUUID()), java.time.Instant.now())).isEqualTo(1);
		assertThat(send(user, "GET", "/api/v1/items/" + card, null)).bodyJson()
			.extractingPath("$.attributes.marketPrice.amount")
			.isEqualTo(25000);
		// Sin cambios en la fuente también queda mirada
		assertThat(livePrices.refresh(List.of(id), java.time.Instant.now())).isZero();
		assertThat(jdbc.sql("SELECT last_synced_at > now() - interval '1 minute' FROM external_references WHERE item_id = :id")
			.param("id", id)
			.query(Boolean.class)
			.single()).isTrue();
	}

	/** Todo lo que tenga la fuente, no solo lo popular; al repetirla, solo lo que falta (ADR-128). */
	@Test
	void importsTheWholeSource() throws InterruptedException {
		LoggedIn admin = new AuthTestSupport(mvc, mail).admin(jdbc);
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/YGOPRODECK", "{\"active\":true}")).hasStatusOk();
		String stats = finishedJob(admin, "{\"type\":\"FULL\",\"all\":true}");
		// Las 620 del catálogo y la «staple»
		assertThat(JsonPath.<Integer>read(stats, "$[0].stats.requested")).isBetween(620, 621);
		assertThat(JsonPath.<Integer>read(stats, "$[0].stats.processed"))
			.isEqualTo(JsonPath.<Integer>read(stats, "$[0].stats.requested"));
		assertThat(JsonPath.<Integer>read(stats, "$[0].stats.failed")).isZero();
		assertThat(jdbc.sql("SELECT count(*) FROM items WHERE title LIKE 'Bulk card %'").query(Integer.class).single())
			.isEqualTo(620);

		String again = finishedJob(admin, "{\"type\":\"FULL\",\"all\":true}");
		// La «staple» solo está ya si la otra prueba la importó: el servidor falso no la da en este lote
		assertThat(JsonPath.<Integer>read(again, "$[0].stats.requested")).isBetween(0, 1);

		// El código de 8 cifras del pie encuentra la carta en cualquier idioma
		assertThat(send(admin, "GET", "/api/v1/integrations/YGOPRODECK/search?q=Mago&passcode=46986414", null)).bodyJson()
			.extractingPath("$[0].title")
			.isEqualTo("Dark Magician");

		// Detener: lo que ya terminó no se puede; lo que está en cola, sí
		String done = JsonPath.read(again, "$[0].id");
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/YGOPRODECK/jobs/" + done + "/cancel", null))
			.hasStatus(HttpStatus.NOT_FOUND);
		jdbc.sql("DELETE FROM external_references WHERE external_id LIKE '90000%'").update();
		jdbc.sql("DELETE FROM items WHERE title LIKE 'Bulk card %'").update();
		String job = JsonPath.read(AuthTestSupport.contentOf(send(admin, "POST", "/api/v1/admin/integrations/YGOPRODECK/jobs",
				"{\"type\":\"FULL\",\"all\":true}").getResponse()), "$.id");
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/YGOPRODECK/jobs/" + job + "/cancel", null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(JsonPath.<String>read(waitForJob(admin), "$[0].status")).isEqualTo("CANCELLED");
		assertThat(jdbc.sql("SELECT count(*) FROM items WHERE title LIKE 'Bulk card %'").query(Integer.class).single())
			.isLessThan(620);
	}

	private String finishedJob(LoggedIn admin, String body) throws InterruptedException {
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/YGOPRODECK/jobs", body)).hasStatus(HttpStatus.ACCEPTED);
		String jobs = waitForJob(admin);
		assertThat(JsonPath.<String>read(jobs, "$[0].status")).as(jobs).isEqualTo("SUCCEEDED");
		return jobs;
	}

	private String waitForJob(LoggedIn admin) throws InterruptedException {
		for (int i = 0; i < 600; i++) {
			String jobs = AuthTestSupport
				.contentOf(send(admin, "GET", "/api/v1/admin/integrations/YGOPRODECK/jobs?limit=1", null).getResponse());
			if (!List.of("QUEUED", "RUNNING").contains(JsonPath.<String>read(jobs, "$[0].status"))) {
				return jobs;
			}
			Thread.sleep(100);
		}
		throw new AssertionError("La importación no termina");
	}

	/** ADR-230: cada impresión es una carta, y el código del pie lleva a todas sus versiones. */
	private void onePieceCards(LoggedIn user) {
		LoggedIn admin = new AuthTestSupport(mvc, mail).admin(jdbc);
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/OPTCG", "{\"active\":true}")).hasStatusOk();
		String hits = body(send(user, "GET", "/api/v1/integrations/OPTCG/search?q=luffy", null));
		assertThat(JsonPath.<List<String>>read(hits, "$[*].title")).containsExactly("Monkey.D.Luffy",
				"Monkey.D.Luffy (Parallel)");
		List<String> ids = JsonPath.read(hits, "$[*].externalId");
		String plain = imported(user, "OPTCG", ids.getFirst());
		assertThat(send(user, "GET", "/api/v1/items/" + plain, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.attributes.game").isEqualTo("ONE_PIECE");
			assertThat(json).extractingPath("$.attributes.set").isEqualTo("Romance Dawn");
			assertThat(json).extractingPath("$.attributes.setCode").isEqualTo("OP01");
			assertThat(json).extractingPath("$.attributes.collectorNumber").isEqualTo("OP01-024");
			assertThat(json).extractingPath("$.attributes.rarityDetail").isEqualTo("Super Rare");
			assertThat(json).extractingPath("$.attributes.crew").asArray().containsExactly("Supernovas", "Straw Hat Crew");
			assertThat(json).extractingPath("$.attributes.counter").isEqualTo("1000");
			assertThat(json).extractingPath("$.attributes.power").isEqualTo(3000);
		});
		String scan = "{\"hobby\":\"tcg\",\"section\":\"ONE_PIECE\",\"text\":\"ruido\",\"footer\":\"SR 0P01-O24\"}";
		String one = body(send(user, "POST", "/api/v1/items/scan/text", scan));
		assertThat(JsonPath.<String>read(one, "$.exactItemId")).as(one).isEqualTo(plain);
		String parallel = imported(user, "OPTCG", ids.getLast());
		String both = body(send(user, "POST", "/api/v1/items/scan/text", scan));
		assertThat(JsonPath.<List<String>>read(both, "$.items[*].id")).as(both).contains(plain, parallel);
		assertThat(JsonPath.<String>read(both, "$.exactItemId")).as("sin dibujo no se sabe cuál es").isNull();
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private String imported(LoggedIn who, String code, String externalId) {
		MvcTestResult result = send(who, "POST", "/api/v1/items/import/" + code + "/" + externalId, null);
		assertThat(result).as(code + " " + externalId).hasStatus(HttpStatus.CREATED);
		return JsonPath.read(AuthTestSupport.contentOf(result.getResponse()), "$.itemId");
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			default -> mvc.get().uri(uri);
		};
		if (who != null) {
			request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		}
		request.header(HttpHeaders.ACCEPT_LANGUAGE, "es");
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
