package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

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

/**
 * Mejoras tras la Fase 18: disputas que se cierran, suscripción editable por administración,
 * menú propio de cada hobby, fuentes REST configurables sin código, preferencias de apariencia e
 * inicio y recuento de items por tipo.
 */
@IntegrationTest
class ExperienceImprovementsTests {

	private static final String GAMING = "01900000-0000-7000-8000-000000000701";

	private static final String GAME_TYPE = "01900000-0000-7000-8000-000000000702";

	static final HttpServer FAKE_API;

	static {
		try {
			FAKE_API = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			FAKE_API.createContext("/v1/cards", ex -> {
				String query = ex.getRequestURI().getRawQuery();
				String path = ex.getRequestURI().getPath();
				if (path.equals("/v1/cards")) {
					send(ex, """
							{"data": [{"code": "OP01-001", "name": "Roronoa Zoro", "img": "/img/zoro.png"},
							          {"code": "OP01-002", "name": "Monkey D. Luffy %s", "img": null}]}
							""".formatted(query == null ? "" : ""));
				}
				else {
					String id = path.substring("/v1/cards/".length());
					send(ex, """
							{"card": {"code": "%s", "name": "Roronoa Zoro", "text": "Líder verde", "released": "2022-07-08",
							          "img": "/img/zoro.png", "rating": 9}}
							""".formatted(id));
				}
			});
			FAKE_API.createContext("/img/", ex -> {
				byte[] png = java.util.Base64.getDecoder().decode(
						"iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");
				ex.getResponseHeaders().add("Content-Type", "image/png");
				ex.sendResponseHeaders(200, png.length);
				try (OutputStream out = ex.getResponseBody()) {
					out.write(png);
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

	@Test
	void disputesCanBeClosedByThePartiesOrByModeration() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn seller = auth.registerVerifyAndLogin();
		LoggedIn buyer = auth.registerVerifyAndLogin();

		// Disputa cerrada por el comprador: recibido y todo bien
		String tx1 = shippedTransaction(seller, buyer);
		assertThat(send(buyer, "POST", tx1 + "/dispute", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.status").isEqualTo("DISPUTED");
			assertThat(json).extractingPath("$.canComplete").isEqualTo(true);
		});
		assertThat(send(seller, "GET", tx1, null)).bodyJson().extractingPath("$.canCancel").isEqualTo(true);
		assertThat(send(buyer, "POST", tx1 + "/complete", null)).bodyJson().extractingPath("$.status").isEqualTo("COMPLETED");

		// Disputa cerrada por el vendedor: acepta la devolución
		String tx2 = shippedTransaction(seller, buyer);
		send(buyer, "POST", tx2 + "/dispute", null);
		assertThat(send(buyer, "POST", tx2 + "/cancel", null)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(seller, "POST", tx2 + "/cancel", null)).bodyJson().extractingPath("$.status").isEqualTo("CANCELLED");

		// Disputa resuelta por moderación (a favor del comprador)
		String tx3 = shippedTransaction(seller, buyer);
		send(buyer, "POST", tx3 + "/dispute", null);
		String id = tx3.substring(tx3.lastIndexOf('/') + 1);
		send(buyer, "POST", tx3 + "/messages", "{\"body\":\"No ha llegado\"}");
		assertThat(send(buyer, "GET", "/api/v1/admin/marketplace/disputes", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "GET", "/api/v1/admin/marketplace/disputes", null)).bodyJson()
			.extractingPath("$[*].id")
			.asArray()
			.contains(id);
		assertThat(send(admin, "GET", "/api/v1/admin/marketplace/disputes/" + id + "/messages", null)).bodyJson()
			.extractingPath("$[*].body")
			.asArray()
			.contains("No ha llegado");
		assertThat(send(admin, "POST", "/api/v1/admin/marketplace/disputes/" + id + "/resolve",
				"{\"outcome\":\"OTRO\"}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, "POST", "/api/v1/admin/marketplace/disputes/" + id + "/resolve",
				"{\"outcome\":\"CANCELLED\",\"note\":\"Sin prueba de envío\"}"))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.status").isEqualTo("CANCELLED");
				assertThat(json).extractingPath("$.resolution").isEqualTo("MODERATOR_BUYER");
				assertThat(json).extractingPath("$.resolutionNote").isEqualTo("Sin prueba de envío");
			});
		assertThat(send(admin, "POST", "/api/v1/admin/marketplace/disputes/" + id + "/resolve",
				"{\"outcome\":\"COMPLETED\"}")).hasStatus(HttpStatus.CONFLICT);
		assertThat(send(admin, "GET", "/api/v1/admin/marketplace/disputes", null)).bodyJson()
			.extractingPath("$[*].id")
			.asArray()
			.doesNotContain(id);
	}

	@Test
	void adminsGiveExtendAndRemovePremiumByHand() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		UUID anaId = userId(ana);
		String uri = "/api/v1/admin/users/" + anaId + "/subscription";
		Instant until = Instant.now().plus(30, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

		assertThat(send(admin, "GET", uri, null)).bodyJson().extractingPath("$.plan").isEqualTo("FREE");
		assertThat(send(ana, "PUT", uri, "{\"plan\":\"PREMIUM\"}")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "PUT", uri, "{\"plan\":\"PREMIUM\",\"endsAt\":\"%s\"}".formatted(until))).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.plan").isEqualTo("PREMIUM");
				assertThat(json).extractingPath("$.provider").isEqualTo("MANUAL");
			});
		assertThat(send(ana, "GET", "/api/v1/me/entitlements", null)).bodyJson()
			.extractingPath("$.features['ai.assist'].enabled")
			.isEqualTo(true);
		// Alargar: misma suscripción, nueva fecha
		Instant later = until.plus(60, ChronoUnit.DAYS);
		assertThat(send(admin, "PUT", uri, "{\"plan\":\"PREMIUM\",\"endsAt\":\"%s\"}".formatted(later))).bodyJson()
			.extractingPath("$.endsAt")
			.asString()
			.startsWith(later.toString().substring(0, 16));
		assertThat(jdbc.sql("SELECT count(*) FROM user_subscriptions WHERE user_id = :u AND provider = 'MANUAL'")
			.param("u", anaId)
			.query(Long.class)
			.single()).isEqualTo(1);
		assertThat(send(admin, "PUT", uri, "{\"plan\":\"PREMIUM\",\"endsAt\":\"2020-01-01T00:00:00Z\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, "PUT", uri, "{\"plan\":\"NOPE\"}")).hasStatus(HttpStatus.BAD_REQUEST);

		// Caducidad automática de lo dado a mano
		jdbc.sql("UPDATE user_subscriptions SET ends_at = now() - interval '1 minute' WHERE user_id = :u AND status = 'ACTIVE'")
			.param("u", anaId)
			.update();
		assertThat(expireManual()).isGreaterThanOrEqualTo(1);
		assertThat(send(admin, "GET", uri, null)).bodyJson().extractingPath("$.plan").isEqualTo("FREE");

		// Ana se entera de cada cambio, y solo de los cambios (ADR-266)
		assertThat(send(admin, "PATCH", "/api/v1/admin/users/" + anaId, "{\"roles\":[\"USER\",\"MODERATOR\"]}"))
			.hasStatusOk();
		assertThat(send(admin, "POST", "/api/v1/admin/users/" + anaId + "/entitlements",
				"{\"featureKey\":\"lists.max_lists\",\"enabled\":true,\"limit\":50}"))
			.hasStatus(HttpStatus.CREATED);
		org.awaitility.Awaitility.await().untilAsserted(() -> {
			List<String> told = jdbc.sql("""
					SELECT payload -> 'change' ->> 'es' FROM notifications
					WHERE recipient_id = :u AND type = 'ACCOUNT_CHANGED'
					""").param("u", anaId).query(String.class).list();
			assertThat(told).hasSize(5)
				.anyMatch(t -> t.startsWith("Te hemos dado Premium hasta el "))
				.anyMatch(t -> t.startsWith("Tu Premium dura ahora hasta el "))
				.anyMatch(t -> t.startsWith("Tu Premium ha terminado."))
				.contains("Tienes un papel nuevo: Moderador.", "Te hemos activado: Listas (50).");
		});
	}

	@Test
	void eachHobbyHasItsOwnMenu() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		// «Escanear» solo sale de serie en los juegos de cartas (V80); aquí se oculta también en ellos
		String tcg = jdbc.sql("SELECT CAST(id AS varchar) FROM hobbies WHERE slug = 'tcg'").query(String.class).single();
		String uri = "/api/v1/admin/hobbies/" + tcg + "/menu";
		String body = body(send(admin, "GET", uri, null));
		String scan = JsonPath.<List<String>>read(body, "$[?(@.route == '/h/:hobby/scan')].id").getFirst();
		assertThat(navRoutes(ana, "tcg")).contains("/h/tcg/scan");
		assertThat(navRoutes(ana, "gaming")).doesNotContain("/h/gaming/scan");

		// Ocultar «Escanear» solo en este hobby y renombrar el catálogo
		String catalog = JsonPath.<List<String>>read(body, "$[?(@.route == '/h/:hobby/catalog')].id").getFirst();
		assertThat(send(ana, "PUT", uri + "/" + scan, "{\"visible\":false}")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "PUT", uri + "/" + scan, "{\"visible\":false}")).hasStatusOk();
		assertThat(send(admin, "PUT", uri + "/" + catalog,
				"{\"visible\":true,\"label\":{\"es\":\"Cartas\",\"en\":\"Cards\"},\"sortOrder\":5,\"primary\":true}"))
			.hasStatusOk()
			.bodyJson()
			.extractingPath("$[?(@.route == '/h/:hobby/catalog')].primary")
			.asArray()
			.containsExactly(true);
		try {
			String nav = body(mvc.get().uri("/api/v1/me/navigation").header(HttpHeaders.AUTHORIZATION, ana.bearer())
				.header(HttpHeaders.ACCEPT_LANGUAGE, "es").exchange());
			assertThat(navRoutes(ana, "tcg")).doesNotContain("/h/tcg/scan");
			assertThat(JsonPath.<List<String>>read(nav, "$.hobbies[?(@.slug == 'tcg')].items[*].label")).contains("Cartas");
			assertThat(JsonPath.<List<String>>read(nav, "$.hobbies[?(@.slug == 'books')].items[*].label"))
				.doesNotContain("Cartas");
			// ADR-164: la sección principal que eligió la administración, solo en este hobby
			assertThat(JsonPath.<List<String>>read(nav, "$.hobbies[?(@.slug == 'tcg')].primary[*]")).containsExactly(catalog);
			assertThat(JsonPath.<List<String>>read(nav, "$.hobbies[?(@.slug == 'books')].primary[*]")).isEmpty();

			// Se coloca arrastrando: el orden entero, sin tocar lo oculto ni los nombres (ADR-381)
			List<String> books = navRoutes(ana, "books");
			List<String> ids = new java.util.ArrayList<>(JsonPath.<List<String>>read(body(send(admin, "GET", uri, null)), "$[*].id"));
			java.util.Collections.reverse(ids);
			String order = "{\"ids\":[\"" + String.join("\",\"", ids) + "\"]}";
			assertThat(send(ana, "PUT", uri + "/order", order)).hasStatus(HttpStatus.FORBIDDEN);
			String moved = body(send(admin, "PUT", uri + "/order", order));
			assertThat(JsonPath.<List<String>>read(moved, "$[*].id")).isEqualTo(ids);
			assertThat(JsonPath.<List<Boolean>>read(moved, "$[?(@.id == '" + scan + "')].visible")).containsExactly(false);
			assertThat(JsonPath.<List<String>>read(moved, "$[?(@.id == '" + catalog + "')].customLabel.es")).containsExactly("Cartas");
			// El catálogo iba el primero (sortOrder 5)
			assertThat(navRoutes(ana, "tcg")).last().isEqualTo("/h/tcg/catalog");
			assertThat(navRoutes(ana, "books")).isEqualTo(books);
			assertThat(send(admin, "PUT", uri + "/order", "{\"ids\":[\"" + java.util.UUID.randomUUID() + "\"]}"))
				.hasStatus(HttpStatus.NOT_FOUND);
		}
		finally {
			jdbc.sql("DELETE FROM hobby_menu_overrides WHERE hobby_id = CAST(:h AS uuid)").param("h", tcg).update();
			send(admin, "PUT", uri + "/" + scan, "{\"visible\":true}");
		}
	}

	private List<String> navRoutes(LoggedIn who, String hobby) throws Exception {
		String nav = body(mvc.get().uri("/api/v1/me/navigation").header(HttpHeaders.AUTHORIZATION, who.bearer())
			.header(HttpHeaders.ACCEPT_LANGUAGE, "es").exchange());
		return JsonPath.read(nav, "$.hobbies[?(@.slug == '" + hobby + "')].items[*].route");
	}

	@Test
	void restSourcesAreConfiguredWithoutCode() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		String base = "http://127.0.0.1:" + FAKE_API.getAddress().getPort() + "/v1";
		String rest = """
				{"baseUrl": "%s", "searchPath": "/cards?name={query}", "resultsPath": "data", "detailPath": "/cards/{id}",
				 "detailResultPath": "card", "idPath": "code", "titlePath": "name", "imagePath": "img",
				 "descriptionPath": "text", "releaseDatePath": "released", "attributes": {"rating": "rating", "developer": "=Bandai"}}
				""".formatted(base);
		String name = "One Piece " + Long.toString(System.nanoTime(), 36);
		MvcTestResult created = send(admin, "POST", "/api/v1/admin/integrations",
				"{\"name\":\"%s\",\"hobby\":\"gaming\",\"contentType\":\"GAME\",\"rest\":%s}".formatted(name, rest));
		assertThat(created).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.custom").isEqualTo(true);
			assertThat(json).extractingPath("$.active").isEqualTo(false);
		});
		String code = JsonPath.read(body(created), "$.code");
		assertThat(code).startsWith("CUSTOM_ONE_PIECE");
		assertThat(send(admin, "POST", "/api/v1/admin/integrations",
				"{\"name\":\"Mala\",\"hobby\":\"gaming\",\"contentType\":\"GAME\",\"rest\":{\"baseUrl\":\"%s\",\"searchPath\":\"/x\"}}"
					.formatted(base))).hasStatus(HttpStatus.BAD_REQUEST);

		assertThat(send(admin, "POST", "/api/v1/admin/integrations/" + code + "/test", null)).hasStatus(HttpStatus.NO_CONTENT);
		String mapping = JsonPath.parse(body(created)).jsonString().contains("mapping") ? "{\"rest\":%s}".formatted(rest) : "{}";
		assertThat(send(admin, "PUT", "/api/v1/admin/integrations/" + code,
				"{\"active\":true,\"mapping\":%s,\"credentials\":{}}".formatted(mapping))).hasStatusOk();

		// Búsqueda e importación con los datos y la imagen de la API
		assertThat(send(admin, "GET", "/api/v1/integrations/" + code + "/search?q=zoro", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$[0].externalId").isEqualTo("OP01-001");
				assertThat(json).extractingPath("$[0].title").isEqualTo("Roronoa Zoro");
				assertThat(json).extractingPath("$[0].coverUrl").asString().endsWith("/img/zoro.png");
			});
		MvcTestResult imported = send(admin, "POST", "/api/v1/items/import/" + code + "/OP01-001", null);
		assertThat(imported).hasStatus(HttpStatus.CREATED);
		String itemId = JsonPath.read(body(imported), "$.itemId");
		assertThat(send(admin, "GET", "/api/v1/items/" + itemId, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.title").isEqualTo("Roronoa Zoro");
			assertThat(json).extractingPath("$.coverUrl").isNotNull();
			assertThat(json).extractingPath("$.attributes.rating").isEqualTo(9);
			assertThat(json).extractingPath("$.attributes.developer").isEqualTo("Bandai");
		});
		// La imagen importada es del sistema: no cuenta en la cuota ni en el límite por hora de quien importa
		assertThat(jdbc.sql("""
				SELECT f.owner_id FROM items i JOIN files f ON f.id = i.cover_file_id WHERE i.id = CAST(:id AS uuid)
				""").param("id", itemId).query(UUID.class).single()).isEqualTo(new UUID(0L, 0L));

		assertThat(send(admin, "DELETE", "/api/v1/admin/integrations/IGDB", null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(admin, "DELETE", "/api/v1/admin/integrations/" + code, null)).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void appearanceHomePreferencesAndTypeCounts() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		assertThat(send(ana, "GET", "/api/v1/me", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.settings.appearance.accent").isEqualTo("AZURE");
			assertThat(json).extractingPath("$.settings.home.mode").isEqualTo("PINNED");
		});
		assertThat(send(ana, "PUT", "/api/v1/me/preferences",
				"{\"appearance\":{\"accent\":\"ROSE\",\"corners\":\"EXTRA\",\"density\":\"COMPACT\"}}")).bodyJson()
			.extractingPath("$.appearance.accent")
			.isEqualTo("ROSE");
		assertThat(send(ana, "PUT", "/api/v1/me/preferences", "{\"home\":{\"mode\":\"ROTATE\",\"intervalSeconds\":3}}"))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.home.mode").isEqualTo("ROTATE");
				assertThat(json).extractingPath("$.home.intervalSeconds").isEqualTo(10);
				assertThat(json).extractingPath("$.appearance.corners").isEqualTo("EXTRA");
			});
		assertThat(send(ana, "PUT", "/api/v1/me/preferences",
				"{\"appearance\":{\"accent\":\"PINK\",\"corners\":\"EXTRA\",\"density\":\"COMPACT\"}}"))
			.hasStatus(HttpStatus.BAD_REQUEST);

		// Un dashboard para cada hobby (ADR-183): elegir el de uno no toca los demás
		UUID one = UUID.randomUUID();
		for (String hobby : java.util.List.of("gaming", "tcg")) {
			assertThat(send(ana, "PUT", "/api/v1/me/preferences",
					"{\"hobbyDashboard\":{\"hobby\":\"%s\",\"dashboardId\":\"%s\"}}".formatted(hobby, one))).hasStatusOk();
		}
		assertThat(send(ana, "PUT", "/api/v1/me/preferences", "{\"hobbyDashboard\":{\"hobby\":\"gaming\"}}")).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.hobbyDashboards").asMap().containsOnlyKeys("tcg");
				assertThat(json).extractingPath("$.home.mode").isEqualTo("ROTATE");
			});
		assertThat(send(ana, "PUT", "/api/v1/me/preferences", "{\"hobbyDashboard\":{\"hobby\":\"../x\"}}"))
			.hasStatus(HttpStatus.BAD_REQUEST);

		// Recuento por tipo para ocultar los tipos vacíos del catálogo
		assertThat(send(null, "GET", "/api/v1/items/type-counts?hobby=gaming", null)).bodyJson()
			.extractingPath("$.GAME")
			.asNumber()
			.satisfies(n -> assertThat(n.longValue()).isPositive());
	}

	@Test
	void onlySellableTypesAndOrganicMarketFilters() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn seller = auth.registerVerifyAndLogin();
		String suffix = Long.toString(System.nanoTime(), 36);

		// El anime no se vende (ni se colecciona)
		assertThat(send(null, "GET", "/api/v1/hobbies/anime-manga", null)).bodyJson()
			.extractingPath("$.contentTypes[?(@.code == 'ANIME')].sellable")
			.asArray()
			.containsExactly(false);
		UUID anime = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, ct.hobby_id, ct.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types ct
				JOIN hobbies h ON h.id = ct.hobby_id WHERE h.slug = 'anime-manga' AND ct.code = 'ANIME'
				""").param("id", anime).param("title", "Anime " + suffix).param("slug", "a-" + anime).update();
		assertThat(send(seller, "POST", "/api/v1/marketplace/listings",
				"{\"itemId\":\"%s\",\"type\":\"SALE\",\"priceCents\":100}".formatted(anime)))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.extractingPath("$.type")
			.asString()
			.endsWith("not-sellable");

		// Un juego anunciado: facetas por hobby, tipo, estado, modalidad y entrega
		UUID game = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				VALUES (:id, CAST(:h AS uuid), CAST(:t AS uuid), 1, :title, :slug, 'ADMIN', 'PUBLISHED')
				""").param("id", game).param("h", GAMING).param("t", GAME_TYPE).param("title", "Facetas " + suffix)
			.param("slug", "f-" + game)
			.update();
		assertThat(send(seller, "PUT", "/api/v1/me/items/" + game, "{\"inCollection\":true}")).hasStatusOk();
		assertThat(send(seller, "POST", "/api/v1/marketplace/listings",
				"{\"itemId\":\"%s\",\"type\":\"SALE_OR_TRADE\",\"priceCents\":900,\"condition\":\"GOOD\",\"shipping\":[\"SHIPPING\"]}"
					.formatted(game)))
			.hasStatus(HttpStatus.CREATED);
		String facets = "/api/v1/marketplace/listings/facets?q=facetas " + suffix;
		assertThat(send(null, "GET", facets, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.hobbies.gaming").isEqualTo(1);
			assertThat(json).extractingPath("$.contentTypes.GAME").isEqualTo(1);
			assertThat(json).extractingPath("$.conditions.GOOD").isEqualTo(1);
			assertThat(json).extractingPath("$.types.SALE").isEqualTo(1);
			assertThat(json).extractingPath("$.types.TRADE").isEqualTo(1);
			assertThat(json).extractingPath("$.shipping.SHIPPING").isEqualTo(1);
			assertThat(json).extractingPath("$.conditions").asMap().doesNotContainKey("MINT");
		});
		// Filtrar por un tipo sin anuncios: no hay resultados, pero la faceta del tipo sigue mostrando los demás
		assertThat(send(null, "GET", "/api/v1/marketplace/listings?contentType=CARD&q=facetas " + suffix, null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);
		assertThat(send(null, "GET", "/api/v1/marketplace/listings?contentType=GAME&q=facetas " + suffix, null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(1);
		assertThat(send(null, "GET", facets + "&contentType=CARD", null)).bodyJson()
			.extractingPath("$.contentTypes.GAME")
			.isEqualTo(1);
		// El submenú de cada hobby no depende de lo elegido (ADR-270)
		assertThat(send(null, "GET", facets + "&hobby=books&contentType=BOOK", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.hobbies.gaming").isEqualTo(1);
			assertThat(json).extractingPath("$.parts[0].hobby").isEqualTo("gaming");
			assertThat(json).extractingPath("$.parts[0].code").isEqualTo("GAME");
			assertThat(json).extractingPath("$.parts[0].section").isEqualTo(false);
			assertThat(json).extractingPath("$.parts[0].count").isEqualTo(1);
		});
	}

	// --- Utilidades ---------------------------------------------------------------------------

	@Autowired
	org.springframework.context.ApplicationContext context;

	private int expireManual() {
		try {
			Object bean = context.getBean(Class.forName("com.hobbycenter.entitlements.internal.ManualSubscriptionExpiry"));
			var method = bean.getClass().getDeclaredMethod("expireNow");
			method.setAccessible(true);
			return (int) method.invoke(bean);
		}
		catch (ReflectiveOperationException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** Venta acordada y enviada; devuelve la ruta de la transacción. */
	private String shippedTransaction(LoggedIn seller, LoggedIn buyer) {
		UUID item = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				VALUES (:id, CAST(:h AS uuid), CAST(:t AS uuid), 1, :title, :slug, 'ADMIN', 'PUBLISHED')
				""").param("id", item).param("h", GAMING).param("t", GAME_TYPE).param("title", "Disputa " + item)
			.param("slug", "d-" + item)
			.update();
		assertThat(send(seller, "PUT", "/api/v1/me/items/" + item, "{\"inCollection\":true}")).hasStatusOk();
		String listing = JsonPath.read(body(send(seller, "POST", "/api/v1/marketplace/listings",
				"{\"itemId\":\"%s\",\"type\":\"SALE\",\"priceCents\":1000}".formatted(item))), "$.id");
		String offer = JsonPath.read(body(send(buyer, "POST", "/api/v1/marketplace/listings/" + listing + "/offers",
				"{\"amountCents\":1000}")), "$.id");
		String tx = JsonPath.read(body(send(seller, "POST", "/api/v1/marketplace/offers/" + offer + "/accept", null)),
				"$.transactionId");
		String uri = "/api/v1/marketplace/transactions/" + tx;
		assertThat(send(seller, "POST", uri + "/ship", null)).bodyJson().extractingPath("$.status").isEqualTo("SHIPPED");
		return uri;
	}

	private UUID userId(LoggedIn who) {
		return jdbc.sql("SELECT id FROM users WHERE username = :u").param("u", who.username()).query(UUID.class).single();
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
			request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		}
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString();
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
