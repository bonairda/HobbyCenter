package com.hobbycenter.steam;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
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
 * Steam (ADR-133) contra un Steam y un IGDB falsos: vincular la cuenta, traer juegos, horas y logros,
 * pasarlos a la colección y actualizarlos.
 */
@IntegrationTest
class SteamFlowTests {

	static final String KEY = "0123456789ABCDEF0123456789ABCDEF";

	static HttpServer server;

	static byte[] png;

	/** Estado del Steam falso. */
	static volatile boolean privateProfile;

	static volatile boolean confirms;

	static volatile int portalMinutes;

	/** Última vez que se entró en Portal 2, en segundos. */
	static volatile long portalPlayed;

	static volatile int portal2Weeks;

	static volatile boolean newGame;

	static volatile boolean igdbDown;

	/** Un juego jugado con el que Steam falla al pedir sus logros. */
	static volatile boolean brokenGame;

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	LoggedIn admin;

	LoggedIn ana;

	@BeforeAll
	static void startStub() throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(4, 6, BufferedImage.TYPE_INT_RGB), "png", out);
		png = out.toByteArray();
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/steam/", SteamFlowTests::steam);
		server.createContext("/openid",
				ex -> reply(ex, 200, "ns:http://specs.openid.net/auth/2.0\nis_valid:" + confirms + "\n", "text/plain"));
		server.createContext("/token", ex -> reply(ex, 200, "{\"access_token\":\"t\",\"expires_in\":5000000}"));
		server.createContext("/v4/", SteamFlowTests::igdb);
		server.createContext("/img/", ex -> reply(ex, 200, png, "image/png"));
		server.start();
	}

	@AfterAll
	static void stopStub() {
		server.stop(0);
	}

	@DynamicPropertySource
	static void urls(DynamicPropertyRegistry registry) {
		registry.add("hobbycenter.integration.igdb.token-url", () -> base() + "/token");
		registry.add("hobbycenter.integration.igdb.api-url", () -> base() + "/v4");
		registry.add("hobbycenter.integration.igdb.image-url", () -> base() + "/img");
		registry.add("hobbycenter.integration.igdb.min-interval", () -> "0ms");
		registry.add("hobbycenter.steam.api-url", () -> base() + "/steam");
		registry.add("hobbycenter.steam.openid-url", () -> base() + "/openid");
		registry.add("hobbycenter.steam.min-interval", () -> "0ms");
		registry.add("hobbycenter.steam.frontend-url", () -> "https://hc.test");
	}

	static String base() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	// --- Servidores falsos -------------------------------------------------------------

	static void steam(HttpExchange ex) throws IOException {
		String uri = ex.getRequestURI().toString();
		if (!uri.contains("key=" + KEY)) {
			reply(ex, 403, "<html>Forbidden</html>", "text/html");
		}
		else if (uri.contains("GetPlayerSummaries")) {
			reply(ex, 200, "{\"response\":{\"players\":[{\"personaname\":\"Ana Steam\","
					+ "\"profileurl\":\"https://steamcommunity.com/id/ana/\"}]}}");
		}
		else if (uri.contains("GetOwnedGames")) {
			// En privado, Steam contesta 200 sin nada dentro
			reply(ex, 200, privateProfile ? "{\"response\":{}}"
					: "{\"response\":{\"game_count\":3,\"games\":["
							+ "{\"appid\":620,\"name\":\"Portal 2\",\"playtime_forever\":" + portalMinutes
							+ ",\"playtime_2weeks\":" + portal2Weeks + ",\"rtime_last_played\":" + portalPlayed + "},"
							+ "{\"appid\":70,\"name\":\"Half-Life\",\"playtime_forever\":0,\"rtime_last_played\":0},"
							+ (brokenGame ? "{\"appid\":1966720,\"name\":\"Lethal Company\",\"playtime_forever\":1469,\"rtime_last_played\":1700000200},"
									: "")
							+ (newGame ? "{\"appid\":440,\"name\":\"Team Fortress 2\",\"playtime_forever\":5,\"rtime_last_played\":1700000100},"
									: "")
							+ "{\"appid\":999,\"name\":\"Herramienta rara\",\"playtime_forever\":10,\"rtime_last_played\":86400}]}}");
		}
		else if (uri.contains("appid=1966720")) {
			reply(ex, 500, "{\"playerstats\":{\"error\":\"Failed to get achievement data\",\"success\":false}}");
		}
		else if (uri.contains("appid=620")) {
			boolean es = uri.contains("l=spanish");
			reply(ex, 200, "{\"playerstats\":{\"success\":true,\"achievements\":["
					+ "{\"apiname\":\"ACH_A\",\"achieved\":1,\"unlocktime\":1600000000,\"name\":\"" + (es ? "Primero" : "First")
					+ "\",\"description\":\"" + (es ? "Empieza" : "Start") + "\"},"
					+ "{\"apiname\":\"ACH_B\",\"achieved\":0,\"unlocktime\":0,\"name\":\"" + (es ? "Segundo" : "Second")
					+ "\",\"description\":\"\"}]}}");
		}
		else {
			reply(ex, 400, "{\"playerstats\":{\"error\":\"Requested app does not have any stats\",\"success\":false}}");
		}
	}

	static void igdb(HttpExchange ex) throws IOException {
		if (igdbDown) {
			reply(ex, 500, "{}");
			return;
		}
		String path = ex.getRequestURI().getPath();
		String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		if (path.endsWith("external_game_sources")) {
			reply(ex, 200, "[{\"id\":7}]");
		}
		else if (path.endsWith("external_games")) {
			assertThat(body).contains("external_game_source = 7");
			// Portal 2 tiene dos fichas con el mismo número: la edición especial no es la buena
			reply(ex, 200, "[" + List
				.of("{\"uid\":\"620\",\"game\":{\"id\":50,\"version_parent\":72}}", "{\"uid\":\"620\",\"game\":{\"id\":72}}",
						"{\"uid\":\"70\",\"game\":{\"id\":231}}", "{\"uid\":\"440\",\"game\":{\"id\":891}}")
				.stream()
				.filter(e -> body.contains(e.substring(7, e.indexOf(',')) + ""))
				.collect(Collectors.joining(",")) + "]");
		}
		else {
			Map<String, String> names = new LinkedHashMap<>();
			names.put("72", "Portal 2 (Steam test)");
			names.put("231", "Half-Life (Steam test)");
			names.put("891", "Team Fortress 2 (Steam test)");
			String ids = body.replaceAll("(?s).*where id = \\(([^)]*)\\).*", "$1");
			reply(ex, 200, "[" + names.entrySet()
				.stream()
				.filter(e -> List.of(ids.split(",")).contains(e.getKey()))
				.map(e -> "{\"id\":" + e.getKey() + ",\"name\":\"" + e.getValue() + "\",\"cover\":{\"image_id\":\"c" + e.getKey()
						+ "\"}}")
				.collect(Collectors.joining(",")) + "]");
		}
	}

	static void reply(HttpExchange ex, int status, String body) throws IOException {
		reply(ex, status, body, "application/json");
	}

	static void reply(HttpExchange ex, int status, String body, String type) throws IOException {
		reply(ex, status, body.getBytes(StandardCharsets.UTF_8), type);
	}

	static void reply(HttpExchange ex, int status, byte[] body, String type) throws IOException {
		ex.getRequestBody().readAllBytes();
		ex.getResponseHeaders().set("Content-Type", type);
		ex.sendResponseHeaders(status, body.length);
		ex.getResponseBody().write(body);
		ex.close();
	}

	// --- Tests ------------------------------------------------------------------------------

	@BeforeEach
	void setUp() {
		privateProfile = false;
		confirms = true;
		portalMinutes = 600;
		portalPlayed = java.time.Instant.now().getEpochSecond() - 3600;
		portal2Weeks = 30;
		newGame = false;
		igdbDown = false;
		brokenGame = false;
		AuthTestSupport support = new AuthTestSupport(mvc, mail);
		admin = support.admin(jdbc);
		ana = support.registerVerifyAndLogin();
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/IGDB",
				"{\"active\":true,\"credentials\":{\"clientId\":\"cid\",\"clientSecret\":\"s\"}}"))
			.hasStatusOk();
		assertThat(send(admin, "PUT", "/api/v1/admin/steam", "{\"apiKey\":\"" + KEY + "\"}")).hasStatusOk();
	}

	@Test
	void bringsGamesHoursAndAchievements() throws InterruptedException {
		link(ana, "76561190000000001");
		String view = synced(ana);
		assertThat(JsonPath.<String>read(view, "$.name")).isEqualTo("Ana Steam");
		assertThat(JsonPath.<String>read(view, "$.error")).isNull();
		assertThat(JsonPath.<Integer>read(view, "$.stats.games")).isEqualTo(3);
		assertThat(JsonPath.<Integer>read(view, "$.stats.minutes")).isEqualTo(610);
		assertThat(JsonPath.<Integer>read(view, "$.stats.unplayed")).isEqualTo(1);
		assertThat(JsonPath.<Integer>read(view, "$.stats.achievementsUnlocked")).isEqualTo(1);
		assertThat(JsonPath.<Integer>read(view, "$.stats.achievementsTotal")).isEqualTo(2);
		assertThat(JsonPath.<Integer>read(view, "$.stats.toAdd")).isEqualTo(2);
		assertThat(JsonPath.<Integer>read(view, "$.stats.notFound")).isEqualTo(1);
		// Las horas de antes de vincular no son de hoy
		assertThat(JsonPath.<List<Integer>>read(view, "$.stats.history[*].minutes")).hasSize(30).containsOnly(0);

		// Lo más jugado primero, con su ficha del catálogo (la del juego, no la de su edición especial)
		String games = body(send(ana, "GET", "/api/v1/me/steam/games", null));
		assertThat(JsonPath.<List<String>>read(games, "$.content[*].appId")).containsExactly("620", "999", "70");
		String item = JsonPath.read(games, "$.content[0].itemId");
		assertThat(JsonPath.<String>read(games, "$.content[0].coverUrl")).isNotNull();
		assertThat(JsonPath.<String>read(games, "$.content[1].itemId")).isNull();
		assertThat(JsonPath.<String>read(games, "$.content[1].lastPlayedAt")).isNull();
		assertThat(JsonPath.<String>read(body(send(ana, "GET", "/api/v1/items/" + item, null)), "$.title"))
			.isEqualTo("Portal 2 (Steam test)");
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", "/api/v1/me/steam/games?filter=NOT_FOUND", null)),
				"$.content[*].appId"))
			.containsExactly("999");

		// Logros en el idioma de la petición, los conseguidos primero
		String achievements = body(send(ana, "GET", "/api/v1/me/steam/games/620/achievements", null));
		assertThat(JsonPath.<List<String>>read(achievements, "$[*].name")).containsExactly("Primero", "Segundo");
		assertThat(JsonPath.<String>read(achievements, "$[0].unlockedAt")).startsWith("2020-09-13");

		// Antes de ponerlo se sabe cuál será (ADR-353)
		assertThat(JsonPath.<String>read(games, "$.content[0].status")).isEqualTo("PLAYING");
		assertThat(JsonPath.<String>read(games, "$.content[1].status")).isNull();
		assertThat(JsonPath.<String>read(games, "$.content[2].status")).isEqualTo("BACKLOG");
		assertThat(JsonPath.<List<String>>read(view, "$.stats.statuses[*].status")).containsExactlyInAnyOrder("PLAYING",
				"BACKLOG");
		// Y con Steam vinculado no se ofrece traer los juegos (ADR-352)
		assertThat(body(send(ana, "GET", "/api/v1/me/items/import/pending?hobby=gaming", null))).isEqualTo("[]");

		// Solo el estado, nunca a la colección (ADR-243); repetirlo no cambia nada
		String added = body(send(ana, "POST", "/api/v1/me/steam/games/add", "{}"));
		assertThat(JsonPath.<Integer>read(added, "$.added")).isEqualTo(2);
		assertThat(JsonPath.<Integer>read(added, "$.failed")).isZero();
		String mine = body(send(ana, "GET", "/api/v1/me/items/" + item, null));
		assertThat(JsonPath.<Boolean>read(mine, "$.inCollection")).isFalse();
		assertThat(JsonPath.<String>read(mine, "$.trackingStatus")).isEqualTo("PLAYING");
		// Su progreso son los logros, y guardar desde la ficha no los cambia (ADR-303)
		assertThat(JsonPath.<Integer>read(mine, "$.progress.achievements")).isEqualTo(1);
		assertThat(JsonPath.<Integer>read(mine, "$.progress.achievementsTotal")).isEqualTo(2);
		assertThat(JsonPath.<Integer>read(mine, "$.progress.percent")).isEqualTo(50);
		assertThat(JsonPath.<Integer>read(body(send(ana, "PATCH", "/api/v1/me/items/" + item,
				"{\"progress\":{\"achievements\":2,\"percent\":100}}")), "$.progress.percent")).isEqualTo(50);
		// Steam no dice cuándo se empezó: el primer logro (ADR-293)
		assertThat(JsonPath.<String>read(mine, "$.startedAt")).isEqualTo("2020-09-13");
		assertThat(JsonPath.<Integer>read(
				body(send(ana, "POST", "/api/v1/me/steam/games/add", "{}")), "$.added"))
			.isZero();

		// Lo que entró en la colección cuando iba allí sale con su estado; una copia con datos se queda
		String half = JsonPath.read(games, "$.content[2].itemId");
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + item, "{\"inCollection\":true}")).hasStatusOk();
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + half, "{\"inCollection\":true,\"trackingStatus\":\"PLAYING\",\"purchasePriceCents\":500}"))
			.hasStatusOk();
		assertThat(JsonPath.<Integer>read(body(send(ana, "GET", "/api/v1/me/steam", null)), "$.stats.inCollection")).isEqualTo(1);
		assertThat(JsonPath.<Integer>read(body(send(ana, "POST", "/api/v1/me/steam/games/take-out", null)), "$.added")).isEqualTo(1);
		mine = body(send(ana, "GET", "/api/v1/me/items/" + item, null));
		assertThat(JsonPath.<Boolean>read(mine, "$.inCollection")).isFalse();
		assertThat(JsonPath.<String>read(mine, "$.trackingStatus")).isEqualTo("PLAYING");
		assertThat(JsonPath.<Boolean>read(body(send(ana, "GET", "/api/v1/me/items/" + half, null)), "$.inCollection")).isTrue();

		// En la ficha del juego
		assertThat(JsonPath.<Integer>read(body(send(ana, "GET", "/api/v1/me/steam/items/" + item, null)), "$.minutes"))
			.isEqualTo(600);

		// Otra persona no ve nada de esto
		LoggedIn luis = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(send(luis, "GET", "/api/v1/me/steam/items/" + item, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(luis, "GET", "/api/v1/me/steam/games/620/achievements", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(luis, "GET", "/api/v1/admin/steam", null)).hasStatus(HttpStatus.FORBIDDEN);

		// Al actualizar, lo jugado desde la última vez se apunta hoy y los juegos nuevos entran solos
		assertThat(send(ana, "PUT", "/api/v1/me/steam", "{\"autoAdd\":true}")).hasStatusOk();
		portalMinutes = 645;
		newGame = true;
		assertThat(send(ana, "POST", "/api/v1/me/steam/sync", null)).hasStatus(HttpStatus.ACCEPTED);
		view = synced(ana);
		assertThat(JsonPath.<Integer>read(view, "$.stats.history[29].minutes")).isEqualTo(50);
		assertThat(JsonPath.<Integer>read(view, "$.stats.toAdd")).isZero();
		games = body(send(ana, "GET", "/api/v1/me/steam/games?q=fortress", null));
		assertThat(JsonPath.<Boolean>read(games, "$.content[0].tracked")).isTrue();

		// Si lo quita, no vuelve a entrar
		String tf2 = JsonPath.read(games, "$.content[0].itemId");
		// Sin logros, la primera sesión, que se ha visto entera
		assertThat(JsonPath.<String>read(body(send(ana, "GET", "/api/v1/me/items/" + tf2, null)), "$.startedAt"))
			.isEqualTo(java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString());
		assertThat(send(ana, "DELETE", "/api/v1/me/items/" + tf2, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "POST", "/api/v1/me/steam/sync", null)).hasStatus(HttpStatus.ACCEPTED);
		assertThat(JsonPath.<Integer>read(synced(ana), "$.stats.toAdd")).isEqualTo(1);

		// Desvincular borra lo de Steam y deja el seguimiento
		assertThat(send(ana, "DELETE", "/api/v1/me/steam", null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(JsonPath.<Boolean>read(body(send(ana, "GET", "/api/v1/me/steam", null)), "$.linked")).isFalse();
		assertThat(jdbc.sql("SELECT count(*) FROM steam_accounts WHERE steam_id = '76561190000000001'").query(Integer.class).single()).isZero();
		assertThat(JsonPath.<String>read(body(send(ana, "GET", "/api/v1/me/items/" + item, null)), "$.trackingStatus"))
			.isEqualTo("PLAYING");
	}

	/** El estado se puede elegir: el mismo para todos o el de alguno en concreto (ADR-353). */
	@Test
	void theStatusCanBeChosen() throws InterruptedException {
		link(ana, "76561190000000008");
		synced(ana);
		assertThat(JsonPath.<Integer>read(body(send(ana, "POST", "/api/v1/me/steam/games/add",
				"{\"status\":\"DROPPED\",\"statuses\":{\"620\":\"ON_HOLD\"}}")), "$.added")).isEqualTo(2);
		String games = body(send(ana, "GET", "/api/v1/me/steam/games", null));
		assertThat(JsonPath.<String>read(games, "$.content[0].status")).isEqualTo("ON_HOLD");
		assertThat(JsonPath.<String>read(games, "$.content[2].status")).isEqualTo("DROPPED");
	}

	/** Lo que se juega pasa a en curso y lo que se deja dos semanas, a pendiente (ADR-382). */
	@Test
	void theStatusFollowsWhatIsPlayed() throws InterruptedException {
		long now = java.time.Instant.now().getEpochSecond();
		link(ana, "76561190000000009");
		synced(ana);
		String games = body(send(ana, "GET", "/api/v1/me/steam/games", null));
		String portal = JsonPath.read(games, "$.content[0].itemId");
		String half = JsonPath.read(games, "$.content[2].itemId");
		// Sin estado no se da de alta; pendiente después de jugar, se respeta
		assertThat(statusAfterSync(portal)).isNull();
		track(portal, "BACKLOG");
		track(half, "PLAYING");
		assertThat(statusAfterSync(portal)).isEqualTo("BACKLOG");

		// Se vuelve a jugar: también si estaba en pausa
		portalPlayed = now + 60;
		assertThat(statusAfterSync(portal)).isEqualTo("PLAYING");
		track(portal, "ON_HOLD");
		portalPlayed = java.time.Instant.now().getEpochSecond() + 60;
		assertThat(statusAfterSync(portal)).isEqualTo("PLAYING");

		// Hace un mes que no entra, pero acaba de ponerlo así: aún no
		portalPlayed = now - 30L * 86400;
		portal2Weeks = 0;
		assertThat(statusAfterSync(portal)).isEqualTo("PLAYING");
		since(portal, 15);
		since(half, 15);
		// Desactivado, no se toca
		assertThat(send(ana, "PUT", "/api/v1/me/steam", "{\"autoStatus\":false}")).hasStatusOk();
		assertThat(statusAfterSync(portal)).isEqualTo("PLAYING");
		String view = body(send(ana, "PUT", "/api/v1/me/steam", "{\"autoStatus\":true}"));
		assertThat(JsonPath.<Boolean>read(view, "$.autoStatus")).isTrue();
		assertThat(JsonPath.<Boolean>read(view, "$.autoAdd")).isFalse();
		assertThat(statusAfterSync(portal)).isEqualTo("BACKLOG");
		// Lo que nunca se ha abierto en Steam se juega en otro sitio
		assertThat(status(half)).isEqualTo("PLAYING");

		// Lo terminado no cambia
		track(portal, "COMPLETED");
		portalPlayed = java.time.Instant.now().getEpochSecond() + 60;
		assertThat(statusAfterSync(portal)).isEqualTo("COMPLETED");
	}

	private void track(String item, String status) {
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + item, "{\"trackingStatus\":\"" + status + "\"}")).hasStatusOk();
	}

	private String status(String item) {
		return JsonPath.read(body(send(ana, "GET", "/api/v1/me/items/" + item, null)), "$.trackingStatus");
	}

	private String statusAfterSync(String item) throws InterruptedException {
		// Sin pasar por el límite de actualizaciones a mano
		jdbc.sql("UPDATE steam_accounts SET next_sync_at = now() - interval '1 minute' WHERE steam_id = '76561190000000009'").update();
		send(ana, "POST", "/api/v1/me/steam/sync", null);
		assertThat(JsonPath.<String>read(synced(ana), "$.error")).isNull();
		return status(item);
	}

	private void since(String item, int days) {
		jdbc.sql("UPDATE user_items SET status_since = now() - make_interval(days => :d) WHERE item_id = :i")
			.param("d", days)
			.param("i", UUID.fromString(item))
			.update();
	}

	/** Un juego con el que Steam falla no corta la actualización: se salta y se vuelve a pedir. */
	@Test
	void aGameSteamFailsOnDoesNotStopTheUpdate() throws InterruptedException {
		brokenGame = true;
		link(ana, "76561190000000007");
		String view = synced(ana);
		assertThat(JsonPath.<String>read(view, "$.error")).isNull();
		assertThat(JsonPath.<String>read(view, "$.lastSyncAt")).isNotNull();
		assertThat(JsonPath.<Integer>read(view, "$.stats.achievementsTotal")).isEqualTo(2);
		assertThat(jdbc.sql("""
				SELECT count(*) FROM steam_games g JOIN steam_accounts a USING (user_id)
				WHERE a.steam_id = '76561190000000007' AND g.app_id = '1966720' AND g.achievements_minutes IS NULL
				""").query(Integer.class).single()).isEqualTo(1);
	}

	@Test
	void aPrivateProfileSaysSo() throws InterruptedException {
		privateProfile = true;
		link(ana, "76561190000000002");
		String view = synced(ana);
		assertThat(JsonPath.<String>read(view, "$.error")).isEqualTo("steam-private");
		assertThat(JsonPath.<String>read(view, "$.lastSyncAt")).isNull();
		// Al hacerlo público y actualizar, entra
		privateProfile = false;
		assertThat(send(ana, "POST", "/api/v1/me/steam/sync", null)).hasStatus(HttpStatus.ACCEPTED);
		view = synced(ana);
		assertThat(JsonPath.<String>read(view, "$.error")).isNull();
		assertThat(JsonPath.<Integer>read(view, "$.stats.games")).isEqualTo(3);
	}

	@Test
	void withoutTheGamesSourceItLooksByName() throws InterruptedException {
		igdbDown = true;
		// Lo que haya encontrado otra prueba no cuenta
		jdbc.sql("UPDATE steam_apps SET item_id = NULL, checked_at = NULL").update();
		UUID item = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, c.hobby_id, c.id, 1, 'Herramienta rara', 'herramienta-rara-steam', 'USER', 'PUBLISHED'
				FROM integrations i JOIN content_types c ON c.id = i.target_content_type_id WHERE i.code = 'IGDB'
				""").param("id", item).update();
		link(ana, "76561190000000005");
		String view = synced(ana);
		assertThat(JsonPath.<String>read(view, "$.error")).isEqualTo("steam-catalog-unavailable");
		// Los juegos, las horas y los logros están, y el que ya estaba en el catálogo, con su ficha
		assertThat(JsonPath.<Integer>read(view, "$.stats.achievementsUnlocked")).isEqualTo(1);
		String games = body(send(ana, "GET", "/api/v1/me/steam/games?q=rara", null));
		assertThat(JsonPath.<String>read(games, "$.content[0].itemId")).isEqualTo(item.toString());
		jdbc.sql("UPDATE steam_apps SET item_id = NULL, checked_at = NULL WHERE app_id = '999'").update();
		jdbc.sql("DELETE FROM items WHERE id = :id").param("id", item).update();
	}

	@Test
	void onlyWhoAskedCanLinkAndSteamHasToConfirm() {
		LoggedIn luis = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();

		// El código de Ana no le sirve a Luis
		String code = param(comeBack(steamUrl(ana, false), "76561190000000003", Map.of()), "steamCode");
		assertThat(confirm(luis, code)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(confirm(ana, code)).hasStatusOk();
		// Una cuenta de Steam, una persona
		code = param(comeBack(steamUrl(luis, false), "76561190000000003", Map.of()), "steamCode");
		assertThat(confirm(luis, code)).hasStatus(HttpStatus.CONFLICT);

		String url = steamUrl(luis, false);
		String id = "76561190000000004";
		// Respuestas que no son de Steam o no son para esta petición
		assertThat(error(comeBack(url, id, Map.of("openid.op_endpoint", "https://evil.test/openid")))).isEqualTo("steam-link-failed");
		assertThat(error(comeBack(url, id, Map.of("openid.claimed_id", "https://evil.test/openid/id/" + id))))
			.isEqualTo("steam-link-failed");
		assertThat(error(comeBack(url, id, Map.of("openid.return_to", "https://evil.test/")))).isEqualTo("steam-link-failed");
		assertThat(error(comeBack(url, id, Map.of("openid.signed", "op_endpoint,return_to,response_nonce"))))
			.isEqualTo("steam-link-failed");
		assertThat(error(comeBack(url, id, Map.of("openid.mode", "cancel")))).isEqualTo("steam-cancelled");
		confirms = false;
		assertThat(error(comeBack(url, id, Map.of()))).isEqualTo("steam-link-failed");
		confirms = true;
		// Un estado inventado, y el de un paso usado en el otro
		assertThat(error(location(mvc.get().uri("/api/v1/auth/steam/callback?state=abc").exchange())))
			.isEqualTo("steam-link-expired");
		String state = param(param(url, "openid.return_to"), "state");
		assertThat(confirm(luis, state)).hasStatus(HttpStatus.BAD_REQUEST);

		// Desde la app se vuelve a la app
		assertThat(comeBack(steamUrl(luis, true), id, Map.of())).startsWith("https://hc.test/auth/app-callback?steamCode=");
		// Y si Android se adelanta, la app puede preguntar cómo acabó (ADR-229)
		assertThat(jdbc.sql("SELECT count(*) FROM app_returns").query(Long.class).single()).isPositive();
	}

	@Test
	void theKeyIsCheckedAndNeverReturned() {
		assertThat(send(admin, "PUT", "/api/v1/admin/steam", "{\"apiKey\":\"FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		// La que había sigue
		String settings = body(send(admin, "GET", "/api/v1/admin/steam", null));
		assertThat(JsonPath.<Boolean>read(settings, "$.hasApiKey")).isTrue();
		assertThat(settings).doesNotContain(KEY);
		assertThat(send(admin, "PUT", "/api/v1/admin/steam", "{\"apiKey\":\"\"}")).hasStatusOk();
		assertThat(send(ana, "POST", "/api/v1/me/steam/link", "{\"app\":false}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(JsonPath.<Boolean>read(body(send(ana, "GET", "/api/v1/me/steam", null)), "$.enabled")).isFalse();
	}

	// --- Pasos --------------------------------------------------------------------------------

	private void link(LoggedIn who, String steamId) {
		assertThat(confirm(who, param(comeBack(steamUrl(who, false), steamId, Map.of()), "steamCode"))).hasStatusOk();
	}

	private String steamUrl(LoggedIn who, boolean app) {
		return JsonPath.read(body(send(who, "POST", "/api/v1/me/steam/link", "{\"app\":" + app + "}")), "$.url");
	}

	private MvcTestResult confirm(LoggedIn who, String code) {
		return send(who, "POST", "/api/v1/me/steam/confirm", "{\"code\":\"" + code + "\"}");
	}

	/** Lo que hace Steam al aceptar: volver a la dirección que se le dio, con su respuesta. */
	private String comeBack(String steamUrl, String steamId, Map<String, String> changes) {
		String returnTo = param(steamUrl, "openid.return_to");
		Map<String, String> openid = new LinkedHashMap<>();
		openid.put("openid.ns", "http://specs.openid.net/auth/2.0");
		openid.put("openid.mode", "id_res");
		openid.put("openid.op_endpoint", base() + "/openid");
		openid.put("openid.claimed_id", "https://steamcommunity.com/openid/id/" + steamId);
		openid.put("openid.identity", "https://steamcommunity.com/openid/id/" + steamId);
		openid.put("openid.return_to", returnTo);
		openid.put("openid.response_nonce", "2026-12-16T00:00:00Zabc");
		openid.put("openid.signed", "signed,op_endpoint,claimed_id,identity,return_to,response_nonce,assoc_handle");
		openid.put("openid.sig", "x");
		openid.putAll(changes);
		String query = openid.entrySet()
			.stream()
			.map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
			.collect(Collectors.joining("&"));
		return location(mvc.get().uri(URI.create(returnTo.replace("https://hc.test", "") + "&" + query)).exchange());
	}

	private static String location(MvcTestResult result) {
		assertThat(result).hasStatus(HttpStatus.FOUND);
		return result.getResponse().getHeader(HttpHeaders.LOCATION);
	}

	private static String error(String location) {
		return param(location, "steamError");
	}

	private static String param(String url, String name) {
		for (String p : url.substring(url.indexOf('?') + 1).split("&")) {
			if (p.startsWith(name + "=")) {
				return URLDecoder.decode(p.substring(name.length() + 1), StandardCharsets.UTF_8);
			}
		}
		throw new AssertionError(name + " not in " + url);
	}

	private String synced(LoggedIn who) throws InterruptedException {
		for (int i = 0; i < 300; i++) {
			String view = body(send(who, "GET", "/api/v1/me/steam", null));
			if (!JsonPath.<Boolean>read(view, "$.syncing")) {
				return view;
			}
			Thread.sleep(100);
		}
		throw new AssertionError("La actualización no termina");
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request.header(HttpHeaders.AUTHORIZATION, who.bearer()).header(HttpHeaders.ACCEPT_LANGUAGE, "es");
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
