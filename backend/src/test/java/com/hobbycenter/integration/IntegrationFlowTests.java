package com.hobbycenter.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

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
 * Fase 7: hobby Gaming sembrado y conector IGDB contra un servidor falso de Twitch +
 * IGDB. Cubre credenciales cifradas, búsqueda, importación a petición (DLC con su juego
 * base), jobs completos e incrementales y permisos.
 */
@IntegrationTest
class IntegrationFlowTests {

	static HttpServer igdb;

	static final AtomicInteger tokenRequests = new AtomicInteger();

	static byte[] png;

	@BeforeAll
	static void startStub() throws IOException {
		BufferedImage image = new BufferedImage(4, 6, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		png = out.toByteArray();
		igdb = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		igdb.createContext("/token", IntegrationFlowTests::token);
		igdb.createContext("/v4/games", IntegrationFlowTests::games);
		igdb.createContext("/v4/platforms", ex -> {
			String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			reply(ex, 200, body.startsWith("search")
					? "[{\"id\":48,\"name\":\"PlayStation 4\",\"platform_logo\":{\"image_id\":\"pl6f\"}}]"
					: "[{\"id\":48,\"name\":\"PlayStation 4\",\"summary\":\"Consola de Sony.\",\"generation\":8,"
							+ "\"category\":1,\"platform_family\":{\"name\":\"PlayStation\"},\"platform_logo\":{\"image_id\":\"pl6f\"},"
							+ "\"updated_at\":1700000000}]");
		});
		igdb.createContext("/img/", ex -> reply(ex, 200, png, "image/png"));
		igdb.start();
	}

	@AfterAll
	static void stopStub() {
		igdb.stop(0);
	}

	@DynamicPropertySource
	static void igdbUrls(DynamicPropertyRegistry registry) {
		registry.add("hobbycenter.integration.igdb.token-url", () -> base() + "/token");
		registry.add("hobbycenter.integration.igdb.api-url", () -> base() + "/v4");
		registry.add("hobbycenter.integration.igdb.image-url", () -> base() + "/img");
		registry.add("hobbycenter.integration.igdb.min-interval", () -> "0ms");
	}

	static String base() {
		return "http://127.0.0.1:" + igdb.getAddress().getPort();
	}

	// --- Servidor falso -------------------------------------------------------------

	static void token(HttpExchange ex) throws IOException {
		String form = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		tokenRequests.incrementAndGet();
		if (!form.contains("client_id=cid") || !form.contains("client_secret=good-secret")) {
			reply(ex, 400, "{\"status\":400,\"message\":\"invalid client secret\"}");
			return;
		}
		reply(ex, 200, "{\"access_token\":\"tok123\",\"expires_in\":5000000,\"token_type\":\"bearer\"}");
	}

	static final String WITCHER = """
			{"id":1942,"name":"The Witcher 3: Wild Hunt","summary":"Geralt busca a Ciri.","url":"https://www.igdb.com/games/the-witcher-3-wild-hunt",
			 "first_release_date":1431993600,"updated_at":1700000000,"cover":{"id":1,"image_id":"co1wyy"},
			 "screenshots":[{"id":2,"image_id":"sc1"},{"id":3,"image_id":"sc2"}],"platforms":[6,48,999],"genres":[12,31],
			 "game_modes":[1],"total_rating":92.6,
			 "age_ratings":[{"id":1,"category":1,"rating":11},{"id":2,"category":2,"rating":5}],
			 "websites":[{"id":1,"category":1,"url":"https://thewitcher.com"}],
			 "involved_companies":[{"id":9,"developer":true,"publisher":false,"company":{"id":1,"name":"CD Projekt RED"}},
			                       {"id":10,"developer":false,"publisher":true,"company":{"id":2,"name":"CD Projekt"}}]}""";

	static final String HEARTS = """
			{"id":3001,"name":"Hearts of Stone","summary":"Expansión.","first_release_date":1444694400,"updated_at":1700000000,
			 "parent_game":1942,"platforms":[6],"genres":[12],"cover":{"id":4,"image_id":"co2"}}""";

	static final String PORTAL = """
			{"id":72,"name":"Portal 2","first_release_date":1303171200,"updated_at":1700000000,"platforms":[6,9],"genres":[9]}""";

	static void games(HttpExchange ex) throws IOException {
		String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
		if (!"Bearer tok123".equals(ex.getRequestHeaders().getFirst("Authorization"))
				|| !"cid".equals(ex.getRequestHeaders().getFirst("Client-ID"))) {
			reply(ex, 401, "{\"message\":\"Authorization Failure\"}");
			return;
		}
		String result;
		if (body.startsWith("search")) {
			result = "[{\"id\":1942,\"name\":\"The Witcher 3: Wild Hunt\",\"first_release_date\":1431993600,"
					+ "\"cover\":{\"id\":1,\"image_id\":\"co1wyy\"},\"platforms\":[6,48]},"
					+ "{\"id\":3001,\"name\":\"Hearts of Stone\",\"platforms\":[6]}]";
		}
		else if (body.contains("updated_at >")) {
			result = "[{\"id\":1942}]";
		}
		else if (body.contains("sort total_rating_count desc")) {
			result = body.contains("offset 0;") ? "[{\"id\":1942},{\"id\":72}]" : "[]";
		}
		else if (body.contains("where id = (")) {
			StringBuilder sb = new StringBuilder("[");
			String ids = body.substring(body.indexOf('(') + 1, body.indexOf(')'));
			for (String id : ids.split(",")) {
				String game = switch (id.trim()) {
					case "1942" -> WITCHER;
					case "3001" -> HEARTS;
					case "72" -> PORTAL;
					default -> null;
				};
				if (game != null) {
					sb.append(sb.length() > 1 ? "," : "").append(game);
				}
			}
			result = sb.append("]").toString();
		}
		else {
			result = "[{\"id\":1}]";
		}
		reply(ex, 200, result);
	}

	static void reply(HttpExchange ex, int status, String json) throws IOException {
		reply(ex, status, json.getBytes(StandardCharsets.UTF_8), "application/json");
	}

	static void reply(HttpExchange ex, int status, byte[] body, String type) throws IOException {
		ex.getResponseHeaders().set("Content-Type", type);
		ex.sendResponseHeaders(status, body.length);
		try (OutputStream os = ex.getResponseBody()) {
			os.write(body);
		}
	}

	// --- Test --------------------------------------------------------------------------

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void gamingHobbyAndIgdbImport() throws InterruptedException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();

		// Hobby Gaming sembrado, con sus tipos y estados de seguimiento
		assertThat(send(null, "GET", "/api/v1/hobbies/gaming", null)).hasStatusOk();
		assertThat(send(ana, "GET", "/api/v1/hobbies/gaming/tracking-states", null)).bodyJson()
			.extractingPath("$[*].code")
			.asArray()
			.containsExactly("PLAYING", "BACKLOG", "ON_HOLD", "FINISHED", "COMPLETED", "DROPPED");
		// Con todos los hobbies, un estado por nombre: «Jugando», «Leyendo»… van aparte (ADR-172)
		assertThat(send(ana, "GET", "/api/v1/widgets/tracking-states", null)).bodyJson()
			.extractingPath("$[*].code")
			.asArray()
			.doesNotHaveDuplicates()
			.contains("PLAYING@gaming:GAME", "COMPLETED@gaming:GAME", "BUILDING@lego:SET")
			.doesNotContain("PLAYING", "READING", "WATCHING", "BUILDING", "PAINTING", "BACKLOG", "SEALED");

		// Sin credenciales: inactiva y no se puede activar
		assertThat(send(admin, "GET", "/api/v1/admin/integrations", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[*].code").asArray().contains("IGDB");
			assertThat(json).extractingPath("$[?(@.code == 'IGDB')].active").asArray().containsExactly(false);
			assertThat(json).extractingPath("$[?(@.code == 'IGDB')].hasCredentials").asArray().containsExactly(false);
			assertThat(json).extractingPath("$[?(@.code == 'IGDB')].credentialKeys[*]").asArray().containsExactly("clientId", "clientSecret");
		});
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/IGDB", "{\"active\":true}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "GET", "/api/v1/integrations?hobby=gaming", null)).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();
		assertThat(send(ana, "GET", "/api/v1/admin/integrations", null)).hasStatus(HttpStatus.FORBIDDEN);

		// Credenciales erróneas: el test de conexión falla
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/IGDB",
				"{\"active\":false,\"credentials\":{\"clientId\":\"cid\",\"clientSecret\":\"bad\"}}"))
			.hasStatusOk();
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/IGDB/test", null)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.extractingPath("$.type")
			.asString()
			.endsWith("integration-auth-failed");

		// Se cambia solo el secreto (el clientId se conserva) y se activa
		MvcTestResult configured = send(admin, "PUT", "/api/v1/admin/integrations/IGDB",
				"{\"active\":true,\"scheduleCron\":\"0 0 4 * * *\",\"credentials\":{\"clientSecret\":\"good-secret\"},"
						+ "\"mapping\":" + mapping(admin) + "}");
		assertThat(configured).hasStatusOk();
		assertThat(AuthTestSupport.contentOf(configured.getResponse())).doesNotContain("good-secret");
		byte[] stored = jdbc.sql("SELECT credentials_encrypted FROM integrations WHERE code = 'IGDB'")
			.query(byte[].class)
			.single();
		assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("good-secret");
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/IGDB/test", null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/IGDB", "{\"active\":true,\"scheduleCron\":\"cada día\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);

		// El usuario ve el proveedor, busca e importa un DLC: se importa también el juego base
		assertThat(send(ana, "GET", "/api/v1/integrations?hobby=gaming", null)).bodyJson()
			.extractingPath("$[0].code")
			.isEqualTo("IGDB");
		assertThat(send(ana, "GET", "/api/v1/integrations/IGDB/search?q=witcher", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].externalId").isEqualTo("1942");
			assertThat(json).extractingPath("$[0].year").isEqualTo(2015);
			assertThat(json).extractingPath("$[0].platforms").asArray().containsExactly("PC (Windows)", "PlayStation 4");
			assertThat(json).extractingPath("$[0].coverUrl").asString().endsWith("/img/t_cover_big/co1wyy.jpg");
			assertThat(json).extractingPath("$[0].itemId").isNull();
		});
		MvcTestResult imported = send(ana, "POST", "/api/v1/items/import/IGDB/3001", null);
		assertThat(imported).hasStatus(HttpStatus.CREATED);
		String dlcId = JsonPath.read(AuthTestSupport.contentOf(imported.getResponse()), "$.itemId");
		assertThat(send(ana, "GET", "/api/v1/items/" + dlcId, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.contentType").isEqualTo("DLC");
			assertThat(json).extractingPath("$.origin").isEqualTo("INTEGRATION");
			assertThat(json).extractingPath("$.status").isEqualTo("PUBLISHED");
			assertThat(json).extractingPath("$.relations[0].type").isEqualTo("EXPANSION_OF");
			assertThat(json).extractingPath("$.relations[0].item.title").isEqualTo("The Witcher 3: Wild Hunt");
		});
		MvcTestResult search = send(ana, "GET", "/api/v1/integrations/IGDB/search?q=witcher", null);
		String witcherId = JsonPath.read(AuthTestSupport.contentOf(search.getResponse()), "$[0].itemId");
		assertThat(witcherId).isNotNull();
		assertThat(send(ana, "GET", "/api/v1/items/" + witcherId, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.contentType").isEqualTo("GAME");
			assertThat(json).extractingPath("$.releaseDate").isEqualTo("2015-05-19");
			assertThat(json).extractingPath("$.attributes.platforms").asArray().containsExactly("PC", "PS4");
			assertThat(json).extractingPath("$.attributes.genres").asArray().containsExactly("RPG", "ADVENTURE");
			assertThat(json).extractingPath("$.attributes.developer").isEqualTo("CD Projekt RED");
			assertThat(json).extractingPath("$.attributes.publisher").isEqualTo("CD Projekt");
			assertThat(json).extractingPath("$.attributes.rating").isEqualTo(93);
			assertThat(json).extractingPath("$.attributes.pegi").isEqualTo("PEGI_18");
			assertThat(json).extractingPath("$.attributes.website").isEqualTo("https://thewitcher.com");
			assertThat(json).extractingPath("$.coverUrl").isNotNull();
			assertThat(json).extractingPath("$.images").asArray().hasSize(2);
		});
		// Importar otra vez devuelve el existente
		assertThat(send(ana, "POST", "/api/v1/items/import/IGDB/1942", null)).hasStatusOk()
			.bodyJson()
			.extractingPath("$.created")
			.isEqualTo(false);
		assertThat(send(ana, "POST", "/api/v1/items/import/IGDB/424242", null)).hasStatus(HttpStatus.NOT_FOUND);

		// Plataformas: aparecen en la búsqueda con id «platform:N» y se importan como tipo PLATFORM
		assertThat(send(ana, "GET", "/api/v1/integrations/IGDB/search?q=playstation", null)).bodyJson()
			.extractingPath("$[*].externalId")
			.asArray()
			.contains("platform:48");
		MvcTestResult platform = send(ana, "POST", "/api/v1/items/import/IGDB/platform:48", null);
		assertThat(platform).hasStatus(HttpStatus.CREATED);
		String platformId = JsonPath.read(AuthTestSupport.contentOf(platform.getResponse()), "$.itemId");
		assertThat(send(ana, "GET", "/api/v1/items/" + platformId, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.contentType").isEqualTo("PLATFORM");
			assertThat(json).extractingPath("$.title").isEqualTo("PlayStation 4");
			assertThat(json).extractingPath("$.attributes.manufacturer").isEqualTo("Sony");
			assertThat(json).extractingPath("$.attributes.platformType").isEqualTo("CONSOLE");
			assertThat(json).extractingPath("$.attributes.generation").isEqualTo(8);
		});

		// Y se puede seguir en la biblioteca con los estados de Gaming
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + witcherId, "{\"inCollection\":true,\"trackingStatus\":\"PLAYING\"}"))
			.hasStatusOk();
		assertThat(send(ana, "GET", "/api/v1/items?hobby=gaming&type=GAME&attr=platforms:PS4", null)).bodyJson()
			.extractingPath("$.content[*].title")
			.asArray()
			.contains("The Witcher 3: Wild Hunt");

		// Importación completa: el juego ya importado no cambia, Portal 2 se crea
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/IGDB/jobs", "{\"type\":\"FULL\",\"limit\":2}"))
			.hasStatus(HttpStatus.ACCEPTED);
		String full = awaitJob(admin);
		assertThat(JsonPath.<String>read(full, "$[0].status")).isEqualTo("SUCCEEDED");
		assertThat(JsonPath.<Integer>read(full, "$[0].stats.created")).isEqualTo(1);
		assertThat(JsonPath.<Integer>read(full, "$[0].stats.unchanged")).isEqualTo(1);

		// Incremental: solo consulta los cambiados y marca la última sincronización
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/IGDB/jobs", "{\"type\":\"INCREMENTAL\"}"))
			.hasStatus(HttpStatus.ACCEPTED);
		String incremental = awaitJob(admin);
		assertThat(JsonPath.<String>read(incremental, "$[0].type")).isEqualTo("INCREMENTAL");
		assertThat(JsonPath.<String>read(incremental, "$[0].status")).isEqualTo("SUCCEEDED");
		assertThat(send(admin, "GET", "/api/v1/admin/integrations", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[?(@.code == 'IGDB')].lastSyncAt").asArray().doesNotContainNull().hasSize(1);
			assertThat(json).extractingPath("$[?(@.code == 'IGDB')].references").asArray().containsExactly(4);
		});

		// «Actualizar fuentes» y «Reanudar lo atascado» (ADR-318): lo que se dejó por imposible hace días vuelve
		assertThat(send(ana, "POST", "/api/v1/admin/integrations/sync", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/sync", null)).hasStatus(HttpStatus.ACCEPTED);
		String synced = awaitJob(admin);
		assertThat(JsonPath.<Integer>read(synced, "$.length()")).isEqualTo(JsonPath.<Integer>read(incremental, "$.length()") + 1);
		jdbc.sql("""
				UPDATE integration_jobs SET status = 'FAILED', params = params || '{"resumes": 5}', finished_at = now() - interval '3 days'
				WHERE type = 'FULL' AND integration_id = (SELECT id FROM integrations WHERE code = 'IGDB')
				""").update();
		assertThat(send(admin, "POST", "/api/v1/admin/integrations/resume", null)).hasStatus(HttpStatus.ACCEPTED);
		String resumed = awaitJob(admin);
		assertThat(JsonPath.<String>read(resumed, "$[0].type")).isEqualTo("FULL");
		assertThat(JsonPath.<String>read(resumed, "$[0].status")).isEqualTo("SUCCEEDED");
		// El token de Twitch se reutiliza entre peticiones
		assertThat(tokenRequests.get()).isLessThanOrEqualTo(4);
	}

	/** El mapping sembrado en V10, tal cual (el PUT lo reenvía). */
	private String mapping(LoggedIn admin) {
		MvcTestResult list = send(admin, "GET", "/api/v1/admin/integrations", null);
		Object mapping = JsonPath.<java.util.List<Object>>read(AuthTestSupport.contentOf(list.getResponse()), "$[?(@.code == 'IGDB')].mapping").getFirst();
		return net.minidev.json.JSONValue.toJSONString(mapping);
	}

	/** Espera a que termine el último job y devuelve el listado. */
	private String awaitJob(LoggedIn admin) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(20));
		while (true) {
			String body = AuthTestSupport
				.contentOf(send(admin, "GET", "/api/v1/admin/integrations/IGDB/jobs", null).getResponse());
			List<String> statuses = JsonPath.read(body, "$[0:1].status");
			if (!statuses.isEmpty() && !List.of("QUEUED", "RUNNING").contains(statuses.getFirst())) {
				return body;
			}
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Job did not finish: " + body);
			}
			Thread.sleep(200);
		}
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
