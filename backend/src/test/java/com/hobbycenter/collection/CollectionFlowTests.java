package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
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
 * Criterio de aceptación de la Fase 5: un usuario sigue un hobby, añade items a su
 * colección y wishlist, cambia estados de seguimiento, crea una lista pública visible
 * en su perfil, y el límite {@code collection.max_items} se respeta.
 */
@IntegrationTest
class CollectionFlowTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	AuthTestSupport auth;

	LoggedIn admin;

	LoggedIn ana;

	String slug;

	String hobbyId;

	String catan;

	String azul;

	@BeforeEach
	void setUp() {
		auth = new AuthTestSupport(mvc, mail);
		admin = auth.admin(jdbc);
		ana = auth.registerVerifyAndLogin();
		slug = "col-" + UUID.randomUUID().toString().substring(0, 8);
		hobbyId = id(send(admin, "POST", "/api/v1/admin/hobbies", "{\"slug\":\"%s\",\"name\":{\"es\":\"Mesa\"}}".formatted(slug)));
		String typeId = id(send(admin, "POST", "/api/v1/admin/hobbies/" + hobbyId + "/content-types",
				"{\"code\":\"GAME\",\"name\":{\"es\":\"Juego\"},\"collectible\":true,\"trackable\":true}"));
		String draft = id(send(admin, "POST", "/api/v1/admin/content-types/" + typeId + "/schemas", "{}"));
		send(admin, "PUT", "/api/v1/admin/schemas/" + draft,
				"{\"attributes\":[{\"key\":\"players\",\"label\":{\"es\":\"Jugadores\"},\"type\":\"INTEGER\"}]}");
		assertThat(send(admin, "POST", "/api/v1/admin/schemas/" + draft + "/publish", "{}")).hasStatusOk();
		for (String module : List.of("COLLECTION", "WISHLIST", "LISTS")) {
			assertThat(send(admin, "PUT", "/api/v1/admin/hobbies/" + hobbyId + "/modules/" + module, "{\"enabled\":true}"))
				.hasStatusOk();
		}
		assertThat(send(admin, "PUT", "/api/v1/admin/hobbies/" + hobbyId + "/modules/TRACKING", """
				{"enabled":true,"config":{"states":[
				  {"code":"PLAYING","label":{"es":"Jugando","en":"Playing"}},
				  {"code":"COMPLETED","label":{"es":"Terminado","en":"Completed"}}]}}
				""")).hasStatusOk();
		assertThat(send(admin, "POST", "/api/v1/admin/hobbies/" + hobbyId + "/activate", "{}")).hasStatusOk();
		catan = item("Catan");
		azul = item("Azul");
	}

	@Test
	void countsWhatIHaveOfEachHobbyAtOnce() {
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + catan, "{\"inCollection\":true}")).hasStatusOk();
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + azul, "{\"inWishlist\":true}")).hasStatusOk();
		assertThat(send(ana, "GET", "/api/v1/me/items/by-hobby", null)).hasStatusOk()
			.bodyJson()
			.isLenientlyEqualTo("[{\"hobby\":\"%s\",\"count\":1}]".formatted(slug));
	}

	/** Lo importado de golpe comparte fecha: cada ficha sale en una página y solo en una (ADR-342). */
	@Test
	void thingsWithTheSameDateKeepTheirOrderBetweenPages() {
		for (String item : List.of(catan, azul)) {
			assertThat(send(ana, "PUT", "/api/v1/me/items/" + item, "{\"inCollection\":true}")).hasStatusOk();
		}
		String mine = "FROM user_items WHERE user_id = (SELECT id FROM users WHERE username = :u)";
		List<UUID> byId = jdbc.sql("SELECT item_id " + mine + " ORDER BY id")
			.param("u", ana.username())
			.query(UUID.class)
			.list();
		// Reescribir una fila la mueve en la tabla: el orden de la base de datos cambia, el de la página no
		for (UUID moved : byId) {
			jdbc.sql("UPDATE user_items SET updated_at = TIMESTAMPTZ '2026-01-01', created_at = TIMESTAMPTZ '2026-01-01' WHERE item_id = :i")
				.param("i", moved)
				.update();
		}
		jdbc.sql("UPDATE user_items SET notes = 'x' WHERE item_id = :i").param("i", byId.getFirst()).update();
		for (String sort : List.of("updated", "added")) {
			for (int page = 0; page < 2; page++) {
				assertThat(send(ana, "GET", "/api/v1/me/items?size=1&sort=" + sort + "&page=" + page, null)).hasStatusOk()
					.bodyJson()
					.extractingPath("$.content[0].itemId")
					.isEqualTo(byId.get(page).toString());
			}
		}
	}

	@Test
	void userBuildsCollectionWishlistTrackingAndPublicList() {
		assertThat(mvc.get().uri("/api/v1/hobbies/{s}/tracking-states", slug).header(HttpHeaders.ACCEPT_LANGUAGE, "en"))
			.hasStatusOk()
			.bodyJson()
			.extractingPath("$[*].label")
			.asArray()
			.containsExactly("Playing", "Completed");

		// Sin relación todavía
		assertThat(send(ana, "GET", "/api/v1/me/items/" + catan, null)).bodyJson()
			.extractingPath("$.exists")
			.isEqualTo(false);

		// Colección (sigue el hobby automáticamente)
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + catan, """
				{"inCollection":true,"quantity":2,"condition":"GOOD","purchasePriceCents":1999,"currency":"eur","personalRating":9}
				""")).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.inCollection").isEqualTo(true);
			assertThat(json).extractingPath("$.currency").isEqualTo("EUR");
			assertThat(json).extractingPath("$.item.title").isEqualTo("Catan");
		});
		assertThat(send(ana, "GET", "/api/v1/me/hobbies", null)).bodyJson()
			.extractingPath("$[*].slug")
			.asArray()
			.contains(slug);

		// Seguimiento (PATCH conserva lo demás) y estado inválido
		assertThat(send(ana, "PATCH", "/api/v1/me/items/" + catan, "{\"trackingStatus\":\"PLAYING\"}")).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.trackingStatus").isEqualTo("PLAYING");
				assertThat(json).extractingPath("$.quantity").isEqualTo(2);
			});
		assertThat(send(ana, "PATCH", "/api/v1/me/items/" + catan, "{\"trackingStatus\":\"WATCHING\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);

		// Wishlist
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + azul, "{\"inWishlist\":true,\"wishlistPriority\":5}"))
			.hasStatusOk();

		assertThat(send(ana, "GET", "/api/v1/me/items?hobby=" + slug + "&inCollection=true", null)).bodyJson()
			.extractingPath("$.content[*].item.title")
			.asArray()
			.containsExactly("Catan");
		assertThat(send(ana, "GET", "/api/v1/me/items?hobby=" + slug + "&q=azu", null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/items/stats?hobby=" + slug, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.collectionCount").isEqualTo(1);
			assertThat(json).extractingPath("$.totalQuantity").isEqualTo(2);
			assertThat(json).extractingPath("$.wishlistCount").isEqualTo(1);
			assertThat(json).extractingPath("$.values[0].amountCents").isEqualTo(3998);
			assertThat(json).extractingPath("$.byStatus.PLAYING").isEqualTo(1);
		});

		// Lo deseado que llega deja de desearse, salvo que se diga lo contrario (ADR-155, ADR-328)
		String prefs = "{\"currency\":\"EUR\",\"updateCollection\":true,\"tradesInAccounts\":true,\"splitBy\":\"VALUE\",\"keepWished\":%s}";
		for (boolean keep : new boolean[] { false, true }) {
			assertThat(send(ana, "PUT", "/api/v1/me/record-preferences", prefs.formatted(keep))).hasStatusOk();
			assertThat(send(ana, "PATCH", "/api/v1/me/items/" + azul, "{\"inCollection\":true}")).bodyJson()
				.extractingPath("$.inWishlist")
				.isEqualTo(keep);
			assertThat(send(ana, "PUT", "/api/v1/me/items/" + azul, "{\"inWishlist\":true,\"wishlistPriority\":5}")).hasStatusOk();
		}

		// Perfil público: colección y wishlist sin precios ni notas
		assertThat(mvc.get().uri("/api/v1/users/{u}/collection", ana.username())).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.content[0].item.title").isEqualTo("Catan");
				assertThat(json).extractingPath("$.content[0].quantity").isEqualTo(2);
				assertThat(json).doesNotHavePath("$.content[0].purchasePriceCents");
			});
		assertThat(mvc.get().uri("/api/v1/users/{u}/wishlist", ana.username())).hasStatusOk()
			.bodyJson()
			.extractingPath("$.content[0].wishlistPriority")
			.isEqualTo(5);

		// Lista pública ordenada, visible en el perfil
		String listId = id(send(ana, "POST", "/api/v1/me/lists", "{\"name\":\"Favoritos\",\"ranked\":true,\"hobby\":\"%s\"}".formatted(slug)));
		assertThat(send(ana, "PUT", "/api/v1/me/lists/" + listId + "/items/" + catan, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "PUT", "/api/v1/me/lists/" + listId + "/items/" + azul, "{\"note\":\"El mejor\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "PUT", "/api/v1/me/lists/" + listId + "/order", "{\"itemIds\":[\"%s\"]}".formatted(azul)))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mvc.get().uri("/api/v1/lists/" + listId)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.items[*].item.title").asArray().containsExactly("Azul", "Catan");
			assertThat(json).extractingPath("$.items[0].note").isEqualTo("El mejor");
			assertThat(json).extractingPath("$.mine").isEqualTo(false);
		});
		assertThat(mvc.get().uri("/api/v1/users/{u}/lists", ana.username())).hasStatusOk()
			.bodyJson()
			.extractingPath("$[0].itemCount")
			.isEqualTo(2);
		assertThat(send(ana, "GET", "/api/v1/me/lists?itemId=" + catan, null)).bodyJson()
			.extractingPath("$[0].containsItem")
			.isEqualTo(true);

		// Una lista privada no se ve desde fuera
		String privateList = id(send(ana, "POST", "/api/v1/me/lists", "{\"name\":\"Secreta\",\"visibility\":\"PRIVATE\"}"));
		assertThat(mvc.get().uri("/api/v1/lists/" + privateList)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, "GET", "/api/v1/lists/" + privateList, null)).hasStatusOk();

		// Privacidad: ocultar la colección
		assertThat(send(ana, "PATCH", "/api/v1/me/settings", """
				{"language":"es","theme":"SYSTEM","timezone":"Europe/Madrid",
				 "privacy":{"showCollection":false,"showWishlist":true,"showLists":true,"showActivity":true}}
				""")).hasStatusOk();
		assertThat(mvc.get().uri("/api/v1/users/{u}/collection", ana.username())).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(ana, "GET", "/api/v1/users/" + ana.username() + "/collection", null)).hasStatusOk();

		// Export CSV
		MvcTestResult csv = send(ana, "GET", "/api/v1/me/items/export?hobby=" + slug, null);
		assertThat(csv).hasStatusOk();
		assertThat(AuthTestSupport.contentOf(csv.getResponse())).contains("item_id,title,hobby,type").contains("Catan").contains("19.99");

		// Quitar todo borra la relación
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + azul, "{}")).bodyJson()
			.extractingPath("$.exists")
			.isEqualTo(false);
	}

	@Test
	void limitsAndModulesAreEnforced() {
		String userId = jdbc.sql("SELECT id::text FROM users WHERE username = :u").param("u", ana.username())
			.query(String.class)
			.single();
		assertThat(send(admin, "POST", "/api/v1/admin/users/" + userId + "/entitlements",
				"{\"featureKey\":\"collection.max_items\",\"enabled\":true,\"limit\":1}")).hasStatus(HttpStatus.CREATED);
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + catan, "{\"inCollection\":true}")).hasStatusOk();
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + azul, "{\"inCollection\":true}"))
			.hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/entitlement-required");
		// La wishlist no cuenta para el límite
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + azul, "{\"inWishlist\":true}")).hasStatusOk();

		// Módulo deshabilitado en el hobby
		assertThat(send(admin, "PUT", "/api/v1/admin/hobbies/" + hobbyId + "/modules/WISHLIST", "{\"enabled\":false}"))
			.hasStatusOk();
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + catan, "{\"inCollection\":true,\"inWishlist\":true}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		// Lo que ya estaba en la wishlist deja de verse (y vuelve al encender el módulo)
		assertThat(send(ana, "GET", "/api/v1/me/items?hobby=" + slug + "&inWishlist=true", null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);
		assertThat(send(ana, "GET", "/api/v1/me/items/stats?hobby=" + slug, null)).bodyJson()
			.extractingPath("$.wishlistCount")
			.isEqualTo(0);
		assertThat(send(admin, "PUT", "/api/v1/admin/hobbies/" + hobbyId + "/modules/WISHLIST", "{\"enabled\":true}"))
			.hasStatusOk();
		assertThat(send(ana, "GET", "/api/v1/me/items?hobby=" + slug + "&inWishlist=true", null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(1);
	}

	/** ADR-155: al conseguirlo deja de desearse, lo mande como lo mande la pantalla. */
	@Test
	void whatEntersTheCollectionLeavesTheWishlist() {
		String url = "/api/v1/me/items/" + azul;
		assertThat(send(ana, "PUT", url, "{\"inWishlist\":true,\"wishlistPriority\":5}")).hasStatusOk();
		assertThat(send(ana, "PUT", url, "{\"inCollection\":true,\"inWishlist\":true,\"wishlistPriority\":5}")).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.inCollection").isEqualTo(true);
				assertThat(json).extractingPath("$.inWishlist").isEqualTo(false);
			});
		// Ya en la colección se puede desear otra copia, y editarla no la quita
		assertThat(send(ana, "PATCH", url, "{\"inWishlist\":true}")).hasStatusOk();
		assertThat(send(ana, "PATCH", url, "{\"quantity\":2}")).hasStatusOk().bodyJson()
			.extractingPath("$.inWishlist")
			.isEqualTo(true);
	}

	@Test
	void ratingsOnlyShowWhereReviewsAreOn() {
		jdbc.sql("UPDATE items SET rating_avg = 8.5, rating_count = 2 WHERE id = :id::uuid").param("id", catan).update();
		// El hobby no tiene el módulo de reseñas: ni nota media en las tarjetas ni orden por valoración
		assertThat(mvc.get().uri("/api/v1/items?hobby={s}&sort=rating,desc", slug)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.content[0].title").isEqualTo("Azul");
			assertThat(json).extractingPath("$.content[?(@.title == 'Catan')].ratingCount").asArray().containsExactly(0);
		});
		assertThat(send(admin, "PUT", "/api/v1/admin/hobbies/" + hobbyId + "/modules/REVIEWS", "{\"enabled\":true}"))
			.hasStatusOk();
		assertThat(mvc.get().uri("/api/v1/items?hobby={s}&sort=rating,desc", slug)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.content[0].title").isEqualTo("Catan");
			assertThat(json).extractingPath("$.content[0].ratingCount").isEqualTo(2);
		});
	}

	@Test
	void mergedItemsMoveToTheCanonicalItem() {
		String duplicate = item("Catan (dup)");
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + duplicate, "{\"inCollection\":true,\"notes\":\"firmado\"}"))
			.hasStatusOk();
		String listId = id(send(ana, "POST", "/api/v1/me/lists", "{\"name\":\"L\"}"));
		send(ana, "PUT", "/api/v1/me/lists/" + listId + "/items/" + duplicate, null);

		assertThat(send(admin, "POST", "/api/v1/admin/items/" + duplicate + "/merge",
				"{\"targetId\":\"%s\"}".formatted(catan))).hasStatusOk();

		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(send(ana, "GET", "/api/v1/me/items/" + catan, null))
			.bodyJson()
			.extractingPath("$.notes")
			.isEqualTo("firmado"));
		assertThat(send(ana, "GET", "/api/v1/lists/" + listId, null)).bodyJson()
			.extractingPath("$.items[0].item.id")
			.isEqualTo(catan);
	}

	@Test
	void contentCanBeReportedAndModerated() {
		String reportId = id(send(ana, "POST", "/api/v1/reports",
				"{\"targetType\":\"ITEM\",\"targetId\":\"%s\",\"reason\":\"WRONG_DATA\",\"details\":\"Año incorrecto\"}".formatted(catan)));
		assertThat(send(ana, "POST", "/api/v1/reports",
				"{\"targetType\":\"ITEM\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(catan)))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(send(ana, "GET", "/api/v1/admin/reports", null)).hasStatus(HttpStatus.FORBIDDEN);

		assertThat(send(admin, "GET", "/api/v1/admin/reports?size=100", null)).hasStatusOk()
			.bodyJson()
			.extractingPath("$.content[?(@.id == '%s')].targetLabel".formatted(reportId))
			.asArray()
			.containsExactly("Catan");
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + reportId + "/resolve", "{\"resolution\":\"Corregido\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + reportId + "/dismiss", null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(jdbc.sql("SELECT action FROM moderation_actions WHERE report_id = :id")
			.param("id", UUID.fromString(reportId))
			.query(String.class)
			.single()).isEqualTo("RESOLVE");
		// Cerrado, se puede volver a reportar
		assertThat(send(ana, "POST", "/api/v1/reports",
				"{\"targetType\":\"ITEM\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(catan)))
			.hasStatus(HttpStatus.CREATED);
	}

	private String item(String title) {
		return id(send(admin, "POST", "/api/v1/admin/items", """
				{"hobby":"%s","type":"GAME","title":"%s","attributes":{"players":4}}
				""".formatted(slug, title)));
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "PATCH" -> mvc.patch().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

	private static String id(MvcTestResult result) {
		return JsonPath.read(AuthTestSupport.contentOf(result.getResponse()), "$.id");
	}

}
