package com.hobbycenter.dashboard;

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
import com.jayway.jsonpath.JsonPath;

/**
 * Criterio de aceptación de la Fase 6: el usuario compone y guarda un dashboard, lo hace
 * público y otro usuario lo ve. Además: dashboard por defecto, límites, módulos,
 * privacidad, plantillas y temas.
 */
@IntegrationTest
class DashboardFlowTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	AuthTestSupport auth;

	LoggedIn admin;

	LoggedIn ana;

	LoggedIn bob;

	String slug;

	String hobbyId;

	String catan;

	@BeforeEach
	void setUp() {
		auth = new AuthTestSupport(mvc, mail);
		admin = auth.admin(jdbc);
		ana = auth.registerVerifyAndLogin();
		bob = auth.registerVerifyAndLogin();
		slug = "dash-" + UUID.randomUUID().toString().substring(0, 8);
		hobbyId = id(send(admin, "POST", "/api/v1/admin/hobbies", "{\"slug\":\"%s\",\"name\":{\"es\":\"Mesa\"}}".formatted(slug)));
		String typeId = id(send(admin, "POST", "/api/v1/admin/hobbies/" + hobbyId + "/content-types",
				"{\"code\":\"GAME\",\"name\":{\"es\":\"Juego\"},\"collectible\":true,\"trackable\":true}"));
		String draft = id(send(admin, "POST", "/api/v1/admin/content-types/" + typeId + "/schemas", "{}"));
		send(admin, "PUT", "/api/v1/admin/schemas/" + draft,
				"{\"attributes\":[{\"key\":\"players\",\"label\":{\"es\":\"Jugadores\"},\"type\":\"INTEGER\"}]}");
		assertThat(send(admin, "POST", "/api/v1/admin/schemas/" + draft + "/publish", "{}")).hasStatusOk();
		for (String module : List.of("COLLECTION", "WISHLIST", "TRACKING")) {
			assertThat(send(admin, "PUT", "/api/v1/admin/hobbies/" + hobbyId + "/modules/" + module, "{\"enabled\":true}"))
				.hasStatusOk();
		}
		assertThat(send(admin, "POST", "/api/v1/admin/hobbies/" + hobbyId + "/activate", "{}")).hasStatusOk();
		catan = id(send(admin, "POST", "/api/v1/admin/items",
				"{\"hobby\":\"%s\",\"type\":\"GAME\",\"title\":\"Catan\",\"attributes\":{}}".formatted(slug)));
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + catan, """
				{"inCollection":true,"purchasePriceCents":4000,"currency":"EUR","trackingStatus":"IN_PROGRESS"}
				""")).hasStatusOk();
	}

	/** ADR-245: secciones con su hobby y categoría dentro de un panel global, y paneles de una categoría. */
	@Test
	void sectionsAndCategoriesKeepThingsApart() {
		String extra = id(send(admin, "POST", "/api/v1/admin/hobbies/" + hobbyId + "/content-types",
				"{\"code\":\"EXTRA\",\"name\":{\"es\":\"Extra\"},\"collectible\":true,\"trackable\":true}"));
		String draft = id(send(admin, "POST", "/api/v1/admin/content-types/" + extra + "/schemas", "{}"));
		send(admin, "PUT", "/api/v1/admin/schemas/" + draft,
				"{\"attributes\":[{\"key\":\"players\",\"label\":{\"es\":\"Jugadores\"},\"type\":\"INTEGER\"}]}");
		assertThat(send(admin, "POST", "/api/v1/admin/schemas/" + draft + "/publish", "{}")).hasStatusOk();
		String sleeves = id(send(admin, "POST", "/api/v1/admin/items",
				"{\"hobby\":\"%s\",\"type\":\"EXTRA\",\"title\":\"Fundas\",\"attributes\":{}}".formatted(slug)));
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + sleeves,
				"{\"inCollection\":true,\"purchasePriceCents\":500,\"currency\":\"EUR\"}")).hasStatusOk();

		String dash = id(send(ana, "POST", "/api/v1/me/dashboards", "{\"name\":\"Todo\"}"));
		MvcTestResult saved = send(ana, "PUT", "/api/v1/me/dashboards/" + dash, """
				{"name":"Todo","visibility":"PRIVATE","isDefault":false,"version":0,"widgets":[
				  {"widget":"COLLECTION_SUMMARY","w":6,"h":1},
				  {"widget":"SECTION","w":12,"h":1,"config":{"title":"Mesa","hobby":"%s"}},
				  {"widget":"RECENTLY_ADDED","w":4,"h":2},
				  {"widget":"SECTION","w":12,"h":1,"config":{"title":"Extras","part":"EXTRA","level":2}},
				  {"widget":"RECENTLY_ADDED","w":4,"h":2},
				  {"widget":"COLLECTION_SUMMARY","w":6,"h":1},
				  {"widget":"SECTION","w":12,"h":1,"config":{"title":"Aparte"}},
				  {"widget":"NOTE","w":4,"h":1}]}
				""".formatted(slug));
		assertThat(saved).hasStatusOk();
		String body = AuthTestSupport.contentOf(saved.getResponse());
		// Nada de después de una sección pasa por encima de ella
		assertThat(JsonPath.<List<Integer>>read(body, "$.widgets[*].y")).containsExactly(0, 1, 2, 4, 5, 5, 7, 8);
		assertThat(JsonPath.<List<String>>read(body, "$.widgets[*].hobby")).containsExactly(null, slug, slug, slug, slug,
				slug, null, null);
		assertThat(JsonPath.<List<String>>read(body, "$.widgets[*].part")).containsExactly(null, null, null, "EXTRA",
				"EXTRA", "EXTRA", null, null);
		List<String> ids = JsonPath.read(body, "$.widgets[*].id");
		assertThat(titles(dash, ids.get(2))).containsExactlyInAnyOrder("Catan", "Fundas");
		assertThat(titles(dash, ids.get(4))).containsExactly("Fundas");
		assertThat(send(ana, "GET", "/api/v1/dashboards/" + dash + "/widgets/" + ids.get(5) + "/data", null)).bodyJson()
			.extractingPath("$.summary.collectionCount")
			.isEqualTo(1);

		// Visto desde una categoría (ADR-256): lo general se queda en ella; lo que ya es de otra, no
		String place = "?hobby=" + slug + "&part=GAME";
		assertThat(titles(dash, ids.get(2), place)).containsExactly("Catan");
		assertThat(titles(dash, ids.get(4), place)).containsExactly("Fundas");
		assertThat(send(ana, "GET", "/api/v1/dashboards/" + dash + "/widgets/" + ids.get(0) + "/data" + place, null))
			.bodyJson()
			.extractingPath("$.summary.collectionCount")
			.isEqualTo(1);

		// Un panel de una categoría: todo lo suyo y nada más
		String only = id(send(ana, "POST", "/api/v1/me/dashboards",
				"{\"name\":\"Juegos\",\"hobby\":\"%s\",\"part\":\"GAME\"}".formatted(slug)));
		assertThat(send(ana, "GET", "/api/v1/me/dashboards/" + only, null)).bodyJson()
			.extractingPath("$.partName")
			.isEqualTo("Juego");
		assertThat(send(ana, "POST", "/api/v1/me/widgets/preview",
				"{\"widget\":\"COLLECTION_SUMMARY\",\"hobby\":\"%s\",\"part\":\"GAME\"}".formatted(slug)))
			.bodyJson()
			.extractingPath("$.summary.collectionCount")
			.isEqualTo(1);
		assertThat(send(ana, "POST", "/api/v1/me/dashboards",
				"{\"name\":\"Mal\",\"hobby\":\"%s\",\"part\":\"NOPE\"}".formatted(slug)))
			.hasStatus(HttpStatus.BAD_REQUEST);
		// El de una categoría se elige aparte del de todo el hobby
		assertThat(send(ana, "PUT", "/api/v1/me/preferences",
				"{\"hobbyDashboard\":{\"hobby\":\"%s:GAME\",\"dashboardId\":\"%s\"}}".formatted(slug, only)))
			.hasStatusOk();
	}

	private List<String> titles(String dashboard, String widget) {
		return titles(dashboard, widget, "");
	}

	private List<String> titles(String dashboard, String widget, String place) {
		return JsonPath.read(AuthTestSupport.contentOf(
				send(ana, "GET", "/api/v1/dashboards/" + dashboard + "/widgets/" + widget + "/data" + place, null).getResponse()),
				"$.items[*].title");
	}

	@Test
	void userComposesSavesAndSharesDashboard() {
		// Dashboard por defecto creado desde la plantilla HOME
		MvcTestResult home = send(ana, "GET", "/api/v1/me/dashboards/default", null);
		assertThat(home).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.isDefault").isEqualTo(true);
			assertThat(json).extractingPath("$.widgets[*].widget").asArray().contains("MY_HOBBIES", "COLLECTION_SUMMARY");
		});
		String homeId = id(home);
		assertThat(send(ana, "GET", "/api/v1/me/dashboards/default", null)).bodyJson()
			.extractingPath("$.id")
			.isEqualTo(homeId);

		// Nuevo dashboard del hobby, compuesto y guardado
		String dashId = id(send(ana, "POST", "/api/v1/me/dashboards", "{\"name\":\"Mi mesa\",\"hobby\":\"%s\"}".formatted(slug)));
		MvcTestResult saved = send(ana, "PUT", "/api/v1/me/dashboards/" + dashId, """
				{"name":"Mi mesa","hobby":"%s","visibility":"PUBLIC","isDefault":false,"theme":"OCEAN","version":0,
				 "widgets":[
				   {"widget":"COLLECTION_SUMMARY","w":12,"h":1},
				   {"widget":"NOW_PLAYING","w":8,"h":2,"config":{"limit":0,"ignored":true}},
				   {"widget":"NOTE","w":4,"h":1,"config":{"text":"Hola"}},
				   {"widget":"WISHLIST_TOP","w":4,"h":2}]}
				""".formatted(slug));
		assertThat(saved).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.themeAccent").isEqualTo("#0277bd");
			assertThat(json).extractingPath("$.widgets[*].x").asArray().containsExactly(0, 0, 8, 8);
			assertThat(json).extractingPath("$.widgets[*].y").asArray().containsExactly(0, 1, 1, 2);
			assertThat(json).extractingPath("$.widgets[1].config").isEqualTo(java.util.Map.of("status", "IN_PROGRESS", "limit", 0));
		});
		List<String> widgetIds = JsonPath.read(AuthTestSupport.contentOf(saved.getResponse()), "$.widgets[*].id");

		// Datos para su dueño (con importes)
		assertThat(send(ana, "GET", "/api/v1/dashboards/%s/widgets/%s/data".formatted(dashId, widgetIds.get(0)), null))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.state").isEqualTo("OK");
				assertThat(json).extractingPath("$.summary.collectionCount").isEqualTo(1);
				assertThat(json).extractingPath("$.summary.values[0].amountCents").isEqualTo(4000);
			});
		assertThat(send(ana, "GET", "/api/v1/dashboards/%s/widgets/%s/data".formatted(dashId, widgetIds.get(1)), null))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.items[0].title").isEqualTo("Catan");
				// El widget se llama como el estado que enseña (ADR-172)
				assertThat(json).extractingPath("$.statusLabel").isEqualTo("En curso");
			});

		// Otro usuario (y sin sesión) lo ve, sin importes
		assertThat(send(bob, "GET", "/api/v1/dashboards/" + dashId, null)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.mine").isEqualTo(false);
			assertThat(json).extractingPath("$.ownerUsername").isEqualTo(ana.username());
		});
		assertThat(mvc.get().uri("/api/v1/dashboards/" + dashId)).hasStatusOk();
		assertThat(send(bob, "GET", "/api/v1/dashboards/%s/widgets/%s/data".formatted(dashId, widgetIds.get(0)), null))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.summary.collectionCount").isEqualTo(1);
				assertThat(json).extractingPath("$.summary.values").asArray().isEmpty();
			});
		assertThat(mvc.get().uri("/api/v1/users/{u}/dashboards", ana.username())).bodyJson()
			.extractingPath("$[*].name")
			.asArray()
			.containsExactly("Mi mesa");

		// Privacidad: sin colección visible, el widget sale como privado; la nota no
		assertThat(send(ana, "PATCH", "/api/v1/me/settings", """
				{"language":"es","theme":"SYSTEM","timezone":"Europe/Madrid",
				 "privacy":{"showCollection":false,"showWishlist":true,"showLists":true,"showActivity":true}}
				""")).hasStatusOk();
		assertThat(send(bob, "GET", "/api/v1/dashboards/%s/widgets/%s/data".formatted(dashId, widgetIds.get(0)), null))
			.bodyJson()
			.extractingPath("$.state")
			.isEqualTo("PRIVATE");
		assertThat(send(bob, "GET", "/api/v1/dashboards/%s/widgets/%s/data".formatted(dashId, widgetIds.get(2)), null))
			.bodyJson()
			.extractingPath("$.text")
			.isEqualTo("Hola");

		// Con los datos de quien mira, nunca los de su dueña (ADR-264)
		assertThat(send(bob, "GET", "/api/v1/dashboards/%s/widgets/%s/data?mine=true".formatted(dashId, widgetIds.get(0)), null))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.state").isEqualTo("OK");
				assertThat(json).extractingPath("$.summary.collectionCount").isEqualTo(0);
			});
		assertThat(mvc.get().uri("/api/v1/dashboards/%s/widgets/%s/data?mine=true".formatted(dashId, widgetIds.get(0))))
			.bodyJson()
			.extractingPath("$.state")
			.isEqualTo("PRIVATE");

		// Privado: solo para su dueño
		assertThat(send(ana, "PUT", "/api/v1/me/dashboards/" + dashId, """
				{"name":"Mi mesa","hobby":"%s","visibility":"PRIVATE","isDefault":true,"widgets":[
				 {"id":"%s","widget":"COLLECTION_SUMMARY","w":12,"h":1}]}
				""".formatted(slug, widgetIds.get(0)))).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.isDefault").isEqualTo(true);
			assertThat(json).extractingPath("$.widgets[0].id").isEqualTo(widgetIds.get(0));
		});
		assertThat(send(bob, "GET", "/api/v1/dashboards/" + dashId, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, "GET", "/api/v1/me/dashboards/default", null)).bodyJson().extractingPath("$.id").isEqualTo(dashId);
	}

	/** Valorar, ordenar por valoración y filtrar por persona (ADR-262). */
	@Test
	void publicDashboardsAreRatedAndFiltered() {
		String good = published(ana, "Panel bueno");
		String plain = published(ana, "Panel sin votos");
		String own = published(bob, "Panel de Bob");
		assertThat(rate(bob, good, 5)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.average").isEqualTo(5.0);
			assertThat(json).extractingPath("$.mine").isEqualTo(5);
		});
		// Cambiarla no suma otro voto; fuera de 1 a 5 o al propio, no
		assertThat(rate(bob, good, 4)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.average").isEqualTo(4.0);
			assertThat(json).extractingPath("$.count").isEqualTo(1);
		});
		assertThat(rate(bob, good, 6)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(rate(bob, own, 5)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

		// Por valoración sale antes, aunque el otro se haya cambiado después; por fecha, al revés
		String mine = "/api/v1/shared-dashboards?owner=" + ana.username();
		assertThat(send(bob, "GET", mine, null)).bodyJson().extractingPath("$[*].id").asArray().containsExactly(good, plain);
		assertThat(send(bob, "GET", mine + "&sort=RECENT", null)).bodyJson()
			.extractingPath("$[*].id")
			.asArray()
			.containsExactly(plain, good);
		assertThat(send(bob, "GET", mine + "&hobby=" + slug, null)).bodyJson().extractingPath("$").asArray().isEmpty();
		assertThat(send(bob, "GET", "/api/v1/shared-dashboards/owners", null)).bodyJson()
			.extractingPath("$[?(@.username=='%s')].count".formatted(ana.username()))
			.asArray()
			.containsExactly(2);

		assertThat(send(bob, "GET", "/api/v1/dashboards/" + good, null)).bodyJson().extractingPath("$.rating.mine").isEqualTo(4);
		assertThat(send(bob, "DELETE", "/api/v1/dashboards/" + good + "/rating", null)).bodyJson()
			.extractingPath("$.count")
			.isEqualTo(0);
		// Uno privado no se puede valorar
		String secret = id(send(ana, "POST", "/api/v1/me/dashboards", "{\"name\":\"Privado\"}"));
		assertThat(rate(bob, secret, 5)).hasStatus(HttpStatus.NOT_FOUND);
	}

	/** Usar el mismo panel varias veces no lo repite (ADR-263). */
	@Test
	void usingADashboardTwiceKeepsOneCopy() throws Exception {
		String source = published(ana, "Panel para copiar");
		String body = "{\"name\":\"Panel para copiar\",\"copyOf\":\"%s\"}".formatted(source);
		java.util.Set<String> copies = java.util.concurrent.ConcurrentHashMap.newKeySet();
		try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
			var all = java.util.stream.IntStream.range(0, 4)
				.mapToObj(i -> pool.submit(() -> copies.add(id(send(bob, "POST", "/api/v1/me/dashboards", body)))))
				.toList();
			for (var f : all) {
				f.get();
			}
		}
		assertThat(copies).hasSize(1);
		String copy = copies.iterator().next();
		assertThat(send(bob, "GET", "/api/v1/dashboards/" + source, null)).bodyJson().extractingPath("$.myCopy").isEqualTo(copy);
		assertThat(send(bob, "GET", "/api/v1/shared-dashboards?owner=" + ana.username(), null)).bodyJson()
			.extractingPath("$[?(@.id=='%s')].myCopy".formatted(source))
			.asArray()
			.containsExactly(copy);
		// Borrada, se puede volver a usar
		assertThat(send(bob, "DELETE", "/api/v1/me/dashboards/" + copy, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(id(send(bob, "POST", "/api/v1/me/dashboards", body))).isNotEqualTo(copy);
	}

	private MvcTestResult rate(LoggedIn who, String dashboard, int stars) {
		return send(who, "PUT", "/api/v1/dashboards/" + dashboard + "/rating", "{\"stars\":" + stars + "}");
	}

	private String published(LoggedIn who, String name) {
		String id = id(send(who, "POST", "/api/v1/me/dashboards", "{\"name\":\"%s\"}".formatted(name)));
		assertThat(send(who, "PUT", "/api/v1/me/dashboards/" + id, """
				{"name":"%s","visibility":"PUBLIC","isDefault":false,"version":0,
				 "widgets":[{"widget":"NOTE","w":4,"h":1,"config":{"text":"Hola"}}]}
				""".formatted(name))).hasStatusOk();
		return id;
	}

	@Test
	void limitsModulesAndValidation() {
		String dashId = id(send(ana, "POST", "/api/v1/me/dashboards", "{\"name\":\"Uno\",\"hobby\":\"%s\"}".formatted(slug)));
		assertThat(send(ana, "POST", "/api/v1/me/dashboards", "{\"name\":\"Dos\"}")).hasStatus(HttpStatus.CREATED);
		assertThat(send(ana, "POST", "/api/v1/me/dashboards", "{\"name\":\"Tres\"}")).hasStatus(HttpStatus.CREATED);
		assertThat(send(ana, "POST", "/api/v1/me/dashboards", "{\"name\":\"Cuatro\"}")).hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/entitlement-required");

		// Tamaño mínimo, widget desconocido, versión antigua
		assertThat(save(dashId, "{\"widget\":\"NOW_PLAYING\",\"w\":2,\"h\":2}", null)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(save(dashId, "{\"widget\":\"NOPE\",\"w\":4,\"h\":2}", null)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(save(dashId, "{\"widget\":\"NOTE\",\"w\":4,\"h\":1,\"config\":{\"text\":5}}", null))
			.hasStatus(HttpStatus.BAD_REQUEST);
		MvcTestResult ok = save(dashId, "{\"widget\":\"NOW_PLAYING\",\"w\":6,\"h\":2}", 0);
		assertThat(ok).hasStatusOk();
		String widgetId = JsonPath.read(AuthTestSupport.contentOf(ok.getResponse()), "$.widgets[0].id");
		assertThat(save(dashId, "{\"widget\":\"NOTE\",\"w\":4,\"h\":1}", 0)).hasStatus(HttpStatus.CONFLICT);

		// Módulo desactivado en el hobby: no se puede añadir y el existente queda no disponible
		assertThat(send(admin, "PUT", "/api/v1/admin/hobbies/" + hobbyId + "/modules/TRACKING", "{\"enabled\":false}"))
			.hasStatusOk();
		assertThat(send(ana, "GET", "/api/v1/widgets?hobby=" + slug, null)).bodyJson()
			.extractingPath("$[?(@.code=='NOW_PLAYING')].unavailable")
			.asArray()
			.containsExactly("MODULE_DISABLED");
		assertThat(save(dashId, "{\"widget\":\"TRACKING_STATS\",\"w\":4,\"h\":2}", null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "GET", "/api/v1/dashboards/%s/widgets/%s/data".formatted(dashId, widgetId), null))
			.bodyJson()
			.extractingPath("$.state")
			.isEqualTo("UNAVAILABLE");

		// Temas: uno que exige una feature que no tiene
		String code = "T" + UUID.randomUUID().toString().substring(0, 6).toUpperCase().replace("-", "");
		assertThat(send(admin, "POST", "/api/v1/admin/themes", """
				{"code":"%s","name":{"es":"Premium"},"tokens":{"accent":"#123456"},"requiredFeature":"premium.themes","active":true}
				""".formatted(code))).hasStatus(HttpStatus.CREATED);
		assertThat(send(admin, "POST", "/api/v1/admin/themes", """
				{"code":"BAD","name":{"es":"Mal"},"tokens":{"accent":"red;}"},"active":true}
				""")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "GET", "/api/v1/themes", null)).bodyJson()
			.extractingPath("$[?(@.code=='%s')].available".formatted(code))
			.asArray()
			.containsExactly(false);
		assertThat(send(ana, "PUT", "/api/v1/me/dashboards/" + dashId,
				"{\"name\":\"Uno\",\"theme\":\"%s\",\"widgets\":[]}".formatted(code)))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		// Tokens del tema: superficie, esquinas y cabecera, con valores cerrados
		String rich = "R" + UUID.randomUUID().toString().substring(0, 6).toUpperCase().replace("-", "");
		assertThat(send(admin, "POST", "/api/v1/admin/themes", """
				{"code":"%s","name":{"es":"Rico"},"tokens":{"accent":"#123456","surface":"#fafafa","surfaceDark":"#202020","radius":4,"header":"filled"},"active":true}
				""".formatted(rich))).hasStatus(HttpStatus.CREATED);
		for (String bad : new String[] { "\"radius\":40", "\"header\":\"red\"", "\"font\":\"x\"" }) {
			assertThat(send(admin, "POST", "/api/v1/admin/themes", """
					{"code":"BAD2","name":{"es":"Mal"},"tokens":{%s},"active":true}
					""".formatted(bad))).hasStatus(HttpStatus.BAD_REQUEST);
		}
		assertThat(send(ana, "PUT", "/api/v1/me/dashboards/" + dashId,
				"{\"name\":\"Uno\",\"theme\":\"%s\",\"widgets\":[]}".formatted(rich))).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.themeAccent").isEqualTo("#123456");
			assertThat(json).extractingPath("$.themeTokens.header").isEqualTo("filled");
			assertThat(json).extractingPath("$.themeTokens.radius").isEqualTo(4);
		});
	}

	@Test
	void templatesAreSharedAndModerated() {
		String dashId = id(send(ana, "POST", "/api/v1/me/dashboards", "{\"name\":\"Base\",\"hobby\":\"%s\"}".formatted(slug)));
		assertThat(send(ana, "POST", "/api/v1/me/dashboards/" + dashId + "/share-as-template", "{\"name\":\"Vacía\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(save(dashId, "{\"widget\":\"RECENTLY_ADDED\",\"w\":8,\"h\":2,\"config\":{\"limit\":4}},"
				+ "{\"widget\":\"NOTE\",\"w\":4,\"h\":1,\"config\":{\"text\":\"Mi secreto\"}}", null)).hasStatusOk();
		MvcTestResult shared = send(ana, "POST", "/api/v1/me/dashboards/" + dashId + "/share-as-template",
				"{\"name\":\"Mesa de Ana\",\"description\":\"Lo que juego\"}");
		assertThat(shared).hasStatus(HttpStatus.CREATED);
		String templateId = id(shared);

		// Pendiente de revisión: solo la ve su autora; administración la aprueba
		assertThat(send(ana, "GET", "/api/v1/dashboard-templates?hobby=" + slug, null)).bodyJson()
			.extractingPath("$[?(@.id == '" + templateId + "')].pendingReview")
			.asArray()
			.containsExactly(true);
		assertThat(send(bob, "GET", "/api/v1/dashboard-templates?hobby=" + slug, null)).bodyJson()
			.extractingPath("$[*].id")
			.asArray()
			.doesNotContain(templateId);
		assertThat(send(bob, "POST", "/api/v1/me/dashboards", "{\"name\":\"Copia\",\"templateId\":\"%s\"}".formatted(templateId)))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(admin, "PATCH", "/api/v1/admin/dashboard-templates/" + templateId, "{\"isPublic\":true}")).bodyJson()
			.extractingPath("$.pendingReview")
			.isEqualTo(false);

		assertThat(send(bob, "GET", "/api/v1/dashboard-templates?hobby=" + slug, null)).bodyJson()
			.extractingPath("$[*].name")
			.asArray()
			.containsSubsequence("Inicio", "Mesa de Ana");
		MvcTestResult copy = send(bob, "POST", "/api/v1/me/dashboards",
				"{\"name\":\"Copia\",\"templateId\":\"%s\"}".formatted(templateId));
		assertThat(copy).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.hobby").isEqualTo(slug);
			assertThat(json).extractingPath("$.widgets[*].widget").asArray().containsExactly("RECENTLY_ADDED", "NOTE");
			assertThat(json).extractingPath("$.widgets[0].config.limit").isEqualTo(4);
			assertThat(json).extractingPath("$.widgets[1].config.text").isEqualTo("");
		});

		// Admin la oculta; las del sistema no se borran
		assertThat(send(admin, "PATCH", "/api/v1/admin/dashboard-templates/" + templateId, "{\"isPublic\":false}"))
			.hasStatusOk();
		assertThat(send(bob, "GET", "/api/v1/dashboard-templates", null)).bodyJson()
			.extractingPath("$[*].id")
			.asArray()
			.doesNotContain(templateId);
		String homeTemplate = jdbc.sql("SELECT id::text FROM dashboard_templates WHERE code = 'HOME'")
			.query(String.class)
			.single();
		assertThat(send(admin, "DELETE", "/api/v1/admin/dashboard-templates/" + homeTemplate, null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(admin, "DELETE", "/api/v1/admin/dashboard-templates/" + templateId, null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "GET", "/api/v1/admin/dashboard-templates", null)).hasStatus(HttpStatus.FORBIDDEN);
	}

	private MvcTestResult save(String dashId, String widgets, Integer version) {
		return send(ana, "PUT", "/api/v1/me/dashboards/" + dashId,
				"{\"name\":\"D\",\"hobby\":\"%s\",\"version\":%s,\"widgets\":[%s]}".formatted(slug, version, widgets));
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "PATCH" -> mvc.patch().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request.header(HttpHeaders.AUTHORIZATION, who.bearer()).header(HttpHeaders.ACCEPT_LANGUAGE, "es");
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

	private static String id(MvcTestResult result) {
		return JsonPath.read(AuthTestSupport.contentOf(result.getResponse()), "$.id");
	}

}
