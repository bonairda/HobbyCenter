package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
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

/**
 * Coleccionar sets (ADR-116): sets de cartas con su lista numerada, marcar rápido, seguirlos como
 * objetivo con aviso de venta, completarlos (aviso y logro), sets propios y series.
 */
@IntegrationTest
class SetsTests {

	static final String CARD_TYPE = "01900000-0000-7000-8000-000000000902";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	WishlistAlerts alerts;

	@Test
	void cardSetChecklistMarkingAndCompletion() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String tag = UUID.randomUUID().toString().substring(0, 8);
		String code = "T" + tag;
		UUID ten = card("Dragón " + tag, code, "Prueba " + tag, "10", "RARE");
		UUID two = card("Elfo " + tag, code, "Prueba " + tag, "2", "COMMON");
		UUID tenA = card("Dragón alt " + tag, code, "Prueba " + tag, "10a", "MYTHIC");
		String key = key("MAGIC~" + code + "~Prueba " + tag);

		// Explorar sin sesión: el set con su total, sin progreso
		assertThat(mvc.get().uri("/api/v1/hobbies/tcg/sets?q=" + tag).exchange()).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.totalElements").isEqualTo(1);
			assertThat(json).extractingPath("$.content[0].key").isEqualTo(key);
			assertThat(json).extractingPath("$.content[0].name").isEqualTo("Prueba " + tag);
			assertThat(json).extractingPath("$.content[0].total").isEqualTo(3);
			assertThat(json).extractingPath("$.content[0].group").isEqualTo("MAGIC");
			assertThat(json).extractingPath("$.content[0].owned").isNull();
		});

		// La lista, en orden natural de número y con la rareza traducida
		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets/" + key, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.members[*].item.id")
				.isEqualTo(List.of(two.toString(), ten.toString(), tenA.toString()));
			assertThat(json).extractingPath("$.members[0].rarityLabel").isIn("Común", "Common");
			// Con lo que filtra el catálogo, para filtrar también aquí (ADR-348)
			assertThat(json).extractingPath("$.members[0].facts.rarity").isEqualTo(List.of("COMMON"));
			assertThat(json).extractingPath("$.members[0].facts.set").isEqualTo(List.of("Prueba " + tag));
			assertThat(json).extractingPath("$.set.owned").isEqualTo(0);
			assertThat(json).extractingPath("$.rarities[*].code").isEqualTo(List.of("COMMON", "RARE", "MYTHIC"));
		});
		// Con otro hobby en la URL no existe
		assertThat(send(ana, "GET", "/api/v1/hobbies/books/sets/" + key, null)).hasStatus(404);

		// Seguirlo como objetivo; marcar dos de una vez
		assertThat(send(ana, "PUT", "/api/v1/me/sets/" + key + "/follow",
				"{\"goal\":true,\"goalDue\":\"2099-01-01\",\"alertOnSale\":true}")).bodyJson()
			.extractingPath("$.follow.goal")
			.isEqualTo(true);
		assertThat(send(ana, "POST", "/api/v1/me/sets/" + key + "/marks",
				"{\"itemIds\":[\"" + two + "\",\"" + ten + "\"],\"owned\":true}")).bodyJson()
			.extractingPath("$.owned")
			.isEqualTo(2);
		assertThat(send(ana, "GET", "/api/v1/me/items/" + two, null)).bodyJson()
			.extractingPath("$.inCollection")
			.isEqualTo(true);
		// Solo items del set
		assertThat(send(ana, "POST", "/api/v1/me/sets/" + key + "/marks",
				"{\"itemIds\":[\"" + UUID.randomUUID() + "\"],\"owned\":true}")).hasStatus(400);

		// Se vende la que falta: aviso a quien sigue el set con aviso
		assertThat(alerts.itemAvailable(tenA, WishlistAlerts.Kind.MARKETPLACE_LISTING, 1250L, "EUR", null,
				"/marketplace/x", null)).isGreaterThanOrEqualTo(1);
		await().atMost(Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(types(ana)).contains("SET_ITEM_AVAILABLE"));

		// Mis sets: sale como objetivo, con el progreso
		assertThat(send(ana, "GET", "/api/v1/me/sets?hobby=tcg", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].key").isEqualTo(key);
			assertThat(json).extractingPath("$[0].owned").isEqualTo(2);
		});

		// La última, desde la ficha del item: el set se completa (aviso y logro, una sola vez)
		send(ana, "PUT", "/api/v1/me/items/" + tenA, "{\"inCollection\":true}");
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
			assertThat(types(ana)).contains("SET_COMPLETED");
			assertThat(jdbc.sql("""
					SELECT count(*) FROM user_achievements ua JOIN achievements a ON a.id = ua.achievement_id
					WHERE ua.user_id = :u AND a.code = 'SET_COMPLETED_1'
					""").param("u", userId(ana)).query(Long.class).single()).isEqualTo(1L);
		});
		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets/" + key, null)).bodyJson()
			.extractingPath("$.set.follow.completedAt")
			.isNotNull();

		// Desmarcar la quita de la colección
		assertThat(send(ana, "POST", "/api/v1/me/sets/" + key + "/marks",
				"{\"itemIds\":[\"" + two + "\"],\"owned\":false}")).bodyJson()
			.extractingPath("$.owned")
			.isEqualTo(2);
		assertThat(send(ana, "GET", "/api/v1/me/items/" + two, null)).bodyJson()
			.extractingPath("$.inCollection")
			.isEqualTo(false);

		// Lo que falta, a la wishlist
		assertThat(send(ana, "POST", "/api/v1/me/sets/" + key + "/wishlist", null)).bodyJson()
			.extractingPath("$.added")
			.isEqualTo(1);
		assertThat(send(ana, "DELETE", "/api/v1/me/sets/" + key + "/follow", null)).hasStatus(204);
		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets/card:nada", null)).hasStatus(404);
	}

	/** Secciones de un hobby (ADR-124): un apartado del menú por juego y todo filtrado por él. */
	@Test
	void sectionsSplitTheHobbyByGame() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String tag = UUID.randomUUID().toString().substring(0, 8);
		UUID magic = card("Dragón " + tag, "M" + tag, "Magia " + tag, "1", "RARE");
		UUID pokemon = card("Ratón " + tag, "P" + tag, "Bolsillo " + tag, "1", "RARE");
		jdbc.sql("UPDATE items SET attributes = attributes || '{\"game\":\"POKEMON\"}', release_date = DATE '2031-05-02' WHERE id = :id")
			.param("id", pokemon)
			.update();
		jdbc.sql("UPDATE items SET release_date = DATE '2031-05-01' WHERE id = :id").param("id", magic).update();

		assertThat(mvc.get().uri("/api/v1/navigation/public").exchange()).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.hobbies[?(@.slug=='tcg')].sections[*].code")
				.asArray()
				.contains("MAGIC", "POKEMON")
				.doesNotContain("LORCANA");
			assertThat(json).extractingPath("$.hobbies[?(@.slug=='books')].sections[*]").asArray().isEmpty();
		});

		send(ana, "PUT", "/api/v1/me/items/" + magic, "{\"inCollection\":true}");
		send(ana, "PUT", "/api/v1/me/items/" + pokemon, "{\"inCollection\":true}");
		assertThat(send(ana, "GET", "/api/v1/me/items?hobby=tcg", null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(2);
		assertThat(send(ana, "GET", "/api/v1/me/items?hobby=tcg&section=POKEMON", null)).bodyJson()
			.extractingPath("$.content[*].itemId")
			.isEqualTo(List.of(pokemon.toString()));
		assertThat(send(ana, "GET", "/api/v1/me/items/stats?hobby=tcg&section=POKEMON", null)).bodyJson()
			.extractingPath("$.collectionCount")
			.isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/items/value?hobby=tcg&section=POKEMON", null)).bodyJson()
			.extractingPath("$.totalItems")
			.isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/sets?hobby=tcg&section=MAGIC", null)).bodyJson()
			.extractingPath("$[*].name")
			.isEqualTo(List.of("Magia " + tag));
		// Un set propio sale en el juego de sus cartas
		String list = JsonPath.read(body(send(ana, "POST", "/api/v1/me/lists",
				"{\"name\":\"Mío-" + tag + "\",\"set\":true,\"hobby\":\"tcg\",\"visibility\":\"PRIVATE\"}")), "$.id");
		send(ana, "PUT", "/api/v1/me/lists/" + list + "/items/" + pokemon, "{}");
		assertThat(send(ana, "GET", "/api/v1/me/sets?hobby=tcg&section=MAGIC", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/sets?hobby=tcg&section=POKEMON", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(2);
		assertThat(mvc.get().uri("/api/v1/hobbies/tcg/releases?month=2031-05&section=MAGIC").exchange()).bodyJson()
			.extractingPath("$[*].id")
			.isEqualTo(List.of(magic.toString()));
		assertThat(mvc.get().uri("/api/v1/marketplace/listings?hobby=tcg&section=LORCANA").exchange()).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);
	}

	/** Lo demás del hobby también va por juego: diario, búsqueda, escaneo, import, comunidades y noticias. */
	@Test
	void sectionsSplitTheWholeHobby() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		String tag = UUID.randomUUID().toString().substring(0, 8);
		UUID magic = card("Grifo " + tag, "G" + tag, "Cielo " + tag, "1", "RARE");
		UUID pokemon = card("Grifo " + tag, "H" + tag, "Nubes " + tag, "1", "RARE");
		jdbc.sql("UPDATE items SET attributes = attributes || '{\"game\":\"POKEMON\"}' WHERE id = :id")
			.param("id", pokemon)
			.update();
		List<String> only = List.of(pokemon.toString());

		assertThat(mvc.get().uri("/api/v1/items/autocomplete?hobby=tcg&section=POKEMON&q=Grifo " + tag).exchange()).bodyJson()
			.extractingPath("$[*].id")
			.isEqualTo(only);
		jdbc.sql("INSERT INTO item_codes (code, item_id) VALUES ('4006381333931', :m), ('4006381333931', :p)")
			.param("m", magic)
			.param("p", pokemon)
			.update();
		assertThat(send(ana, "GET", "/api/v1/items/scan/code?hobby=tcg&section=POKEMON&code=4006381333931", null)).bodyJson()
			.extractingPath("$[*].id")
			.isEqualTo(only);
		assertThat(send(ana, "POST", "/api/v1/items/scan/text",
				"{\"hobby\":\"tcg\",\"section\":\"POKEMON\",\"text\":\"Grifo " + tag + "\"}")).bodyJson()
			.extractingPath("$.items[*].id")
			.isEqualTo(only);

		// Import: por título solo se empareja con lo del juego, y lo de otro juego se rechaza
		assertThat(send(ana, "POST", "/api/v1/me/items/import/preview", "{\"hobby\":\"tcg\",\"section\":\"POKEMON\",\"csv\":\"title\\nGrifo "
				+ tag + "\"}")).bodyJson().extractingPath("$.rows[*].candidate.itemId").isEqualTo(only);
		assertThat(send(ana, "POST", "/api/v1/me/items/import/preview", "{\"hobby\":\"tcg\",\"section\":\"POKEMON\",\"csv\":\"item_id\\n"
				+ magic + "\"}")).bodyJson().extractingPath("$.rows[0].error").isEqualTo("wrong-section");

		for (UUID id : List.of(magic, pokemon)) {
			assertThat(send(ana, "POST", "/api/v1/me/journal",
					"{\"itemId\":\"" + id + "\",\"kind\":\"PLAY\",\"day\":\"2026-05-01\",\"durationMinutes\":30}")).hasStatus(201);
		}
		assertThat(send(ana, "GET", "/api/v1/me/journal?hobby=tcg", null)).bodyJson().extractingPath("$.minutes").isEqualTo(60);
		assertThat(send(ana, "GET", "/api/v1/me/journal?hobby=tcg&section=POKEMON", null)).bodyJson()
			.extractingPath("$.entries[*].item.id")
			.isEqualTo(only);

		// Explorar: un set propio público sale en el juego de sus cartas
		String list = JsonPath.read(body(send(ana, "POST", "/api/v1/me/lists",
				"{\"name\":\"Público-" + tag + "\",\"set\":true,\"hobby\":\"tcg\",\"visibility\":\"PUBLIC\"}")), "$.id");
		send(ana, "PUT", "/api/v1/me/lists/" + list + "/items/" + pokemon, "{}");
		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets?group=POKEMON&q=" + tag, null)).bodyJson()
			.extractingPath("$.content[*].key")
			.asArray()
			.hasSize(2);
		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets?group=MAGIC&q=" + tag, null)).bodyJson()
			.extractingPath("$.content[*].name")
			.isEqualTo(List.of("Cielo " + tag));

		// Una comunidad de cartas es de un juego
		assertThat(send(ana, "POST", "/api/v1/communities", "{\"name\":\"Sin juego " + tag + "\",\"hobby\":\"tcg\"}")).hasStatus(400);
		assertThat(send(ana, "POST", "/api/v1/communities",
				"{\"name\":\"Club " + tag + "\",\"hobby\":\"tcg\",\"section\":\"POKEMON\"}")).hasStatus(201);
		assertThat(send(ana, "GET", "/api/v1/communities?hobby=tcg&section=POKEMON&q=" + tag, null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/communities?hobby=tcg&section=MAGIC&q=" + tag, null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);

		// Las noticias son del juego de su fuente
		UUID source = UUID.randomUUID();
		jdbc.sql("INSERT INTO news_sources (id, name, url, hobby_id, section) SELECT :id, 'Fuente', :url, id, 'POKEMON' FROM hobbies WHERE slug = 'tcg'")
			.param("id", source)
			.param("url", "https://example.com/" + tag)
			.update();
		jdbc.sql("INSERT INTO news (id, source_id, hobby_id, external_id, title, url, language, published_at) SELECT :id, :s, id, :tag, 'Nueva', 'https://example.com/n', 'es', now() FROM hobbies WHERE slug = 'tcg'")
			.param("id", UUID.randomUUID())
			.param("s", source)
			.param("tag", tag)
			.update();
		assertThat(mvc.get().uri("/api/v1/news?hobby=tcg&section=POKEMON").exchange()).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(1);
		assertThat(mvc.get().uri("/api/v1/news?hobby=tcg&section=MAGIC").exchange()).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);
	}

	/** La portada de una expansión es su carta más cara, sea cual sea su rareza (ADR-173). */
	/** ADR-332: un precintado es del juego y vale lo suyo, pero no va en sets ni se toma por una carta. */
	@Test
	void sealedProductsBelongToTheGameButNotToItsSets() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		String tag = "Precinto" + Long.toString(System.nanoTime(), 36);
		UUID box = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED', CAST(:a AS jsonb) FROM content_types t
				WHERE t.code = 'SEALED'
				""")
			.param("id", box)
			.param("title", tag + " Booster Box")
			.param("slug", "box-" + box)
			.param("a", """
					{"game": "LORCANA", "kind": "BOOSTER_BOX", "set": "%s", "setCode": "%s", "marketPrice": {"amount": 12345, "currency": "EUR"}}
					""".formatted(tag, tag))
			.update();

		assertThat(send(ana, "GET", "/api/v1/items?hobby=tcg&type=SEALED&attr=game:LORCANA&attr=kind:BOOSTER_BOX&q=" + tag, null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.content[0].id").isEqualTo(box.toString());
				assertThat(json).extractingPath("$.content[0].market.amountCents").isEqualTo(12345);
				assertThat(json).extractingPath("$.content[0].market.source").isEqualTo("TCGPLAYER");
				assertThat(json).extractingPath("$.content[0].market.url").asString().contains("/Lorcana/Products/Search");
			});
		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets?q=" + tag, null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + box, "{\"inCollection\":true}")).hasStatusOk();
		assertThat(send(ana, "GET", "/api/v1/me/items?hobby=tcg&section=LORCANA&inCollection=true", null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(1);
	}

	@Test
	void theCoverIsTheMostExpensiveCard() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String tag = UUID.randomUUID().toString().substring(0, 8);
		String set = "Portada " + tag;
		price(card("Común " + tag, "P" + tag, set, "1", "COMMON"), "Common", 10);
		UUID hyper = price(card("Hiper " + tag, "P" + tag, set, "2", "RARE"), "Hyper rare", 90000);
		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets?q=" + tag, null)).bodyJson()
			.extractingPath("$.content[0].cover.id")
			.isEqualTo(hyper.toString());
		price(card("SAR " + tag, "P" + tag, set, "3", "RARE"), "Special illustration rare", 7000);
		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets?q=" + tag, null)).bodyJson()
			.extractingPath("$.content[0].cover.id")
			.isEqualTo(hyper.toString());
		UUID promo = price(card("Promo " + tag, "P" + tag, set, "4", "SPECIAL"), "Promo", 95000);
		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets?q=" + tag, null)).bodyJson()
			.extractingPath("$.content[0].cover.id")
			.isEqualTo(promo.toString());
	}

	/** La administración elige otra portada y puede volver a la automática (ADR-173). */
	@Test
	void theTeamCanChooseTheCover() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn admin = auth.admin(jdbc);
		String tag = UUID.randomUUID().toString().substring(0, 8);
		String code = "E" + tag;
		UUID cheap = price(card("Barata " + tag, code, "Elegida " + tag, "1", "COMMON"), "Common", 10);
		UUID dear = price(card("Cara " + tag, code, "Elegida " + tag, "2", "RARE"), "Hyper rare", 90000);
		String url = "/api/v1/admin/items/" + cheap + "/set-cover";
		assertThat(send(ana, "PUT", url, null)).hasStatus(403);
		assertThat(send(admin, "PUT", url, null)).hasStatus(204);
		assertCover(ana, code, cheap, true);

		// Si la carta elegida deja de estar publicada, vuelve la más cara
		jdbc.sql("UPDATE items SET status = 'REJECTED' WHERE id = :id").param("id", cheap).update();
		assertCover(ana, code, dear, false);
		jdbc.sql("UPDATE items SET status = 'PUBLISHED' WHERE id = :id").param("id", cheap).update();

		assertThat(send(admin, "DELETE", "/api/v1/admin/items/" + dear + "/set-cover", null)).hasStatus(204);
		assertCover(ana, code, dear, false);
		// Algo que no es una carta no está en ninguna expansión
		assertThat(send(admin, "PUT", "/api/v1/admin/items/" + item("Juego " + tag) + "/set-cover", null))
			.hasStatus(422);
	}

	/** El equipo mete una promo en la expansión y quita una carta suya; la fuente no manda (ADR-379). */
	@Test
	void theTeamCanChangeTheCardsOfAnExpansion() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn admin = auth.admin(jdbc);
		String tag = UUID.randomUUID().toString().substring(0, 8);
		UUID one = card("Uno " + tag, "X" + tag, "Aniversario " + tag, "1", "COMMON");
		UUID two = card("Dos " + tag, "X" + tag, "Aniversario " + tag, "2", "COMMON");
		UUID promo = card("Promo " + tag, "P" + tag, "Promos " + tag, "1", "SPECIAL");
		UUID other = card("Otra " + tag, "O" + tag, "Otra " + tag, "1", "COMMON");
		jdbc.sql("UPDATE items SET attributes = attributes || '{\"game\": \"POKEMON\"}' WHERE id = :id").param("id", other).update();
		String set = key("MAGIC~X" + tag + "~Aniversario " + tag);
		String promos = key("MAGIC~P" + tag + "~Promos " + tag);
		String url = "/api/v1/admin/sets/" + set + "/items";
		String page = "/api/v1/hobbies/tcg/sets/" + set;

		assertThat(send(ana, "PUT", url, edit(true, promo))).hasStatus(403);
		assertThat(send(ana, "GET", "/api/v1/admin/sets/" + set + "/removed", null)).hasStatus(403);
		// Ni cartas de otro juego ni algo que no es una carta
		assertThat(send(admin, "PUT", url, edit(true, other))).hasStatus(400);
		assertThat(send(admin, "PUT", url, edit(true, item("Juego " + tag)))).hasStatus(400);

		// La promo va detrás, con su código para no confundirse con la 1 de la expansión, y sigue en la suya
		assertThat(send(admin, "PUT", url, edit(true, promo, one))).hasStatus(204);
		assertThat(send(ana, "GET", page, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.members[*].item.id")
				.isEqualTo(List.of(one.toString(), two.toString(), promo.toString()));
			assertThat(json).extractingPath("$.members[*].number").isEqualTo(List.of("1", "2", "P" + tag + "1"));
			assertThat(json).extractingPath("$.members[*].added").isEqualTo(List.of(false, false, true));
			assertThat(json).extractingPath("$.set.total").isEqualTo(3);
		});
		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets/" + promos, null)).bodyJson()
			.extractingPath("$.set.total")
			.isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/items/" + promo + "/sets", null)).bodyJson()
			.extractingPath("$[*].key")
			.asArray()
			.containsExactlyInAnyOrder(set, promos);

		// Tener la promo cuenta en las dos, también en «Mis listas»
		send(ana, "POST", "/api/v1/me/sets/" + set + "/marks", "{\"itemIds\":[\"" + promo + "\"],\"owned\":true}");
		assertThat(send(ana, "GET", "/api/v1/me/sets?hobby=tcg", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[*].key").asArray().contains(set, promos);
			assertThat(json).extractingPath("$[?(@.key == '" + set + "')].owned").isEqualTo(List.of(1));
			assertThat(json).extractingPath("$[?(@.key == '" + set + "')].total").isEqualTo(List.of(3));
		});

		// Quitar una suya y devolverla
		assertThat(send(admin, "PUT", url, edit(false, two))).hasStatus(204);
		assertThat(send(ana, "GET", page, null)).bodyJson().extractingPath("$.members[*].item.id")
			.isEqualTo(List.of(one.toString(), promo.toString()));
		assertThat(send(ana, "GET", "/api/v1/items/" + two + "/sets", null)).bodyJson().extractingPath("$.length()").isEqualTo(0);
		assertThat(send(admin, "GET", "/api/v1/admin/sets/" + set + "/removed", null)).bodyJson()
			.extractingPath("$[*].id")
			.isEqualTo(List.of(two.toString()));
		// Sin ninguna suya, la expansión desaparecería
		assertThat(send(admin, "PUT", url, edit(false, one))).hasStatus(422);
		assertThat(send(admin, "PUT", url, edit(true, two))).hasStatus(204);

		// Al unir la promo con otra repetida, la que queda sigue en la expansión
		UUID better = card("Promo buena " + tag, "P" + tag, "Promos " + tag, "2", "SPECIAL");
		assertThat(send(admin, "POST", "/api/v1/admin/items/" + promo + "/merge", "{\"targetId\":\"" + better + "\"}"))
			.hasStatusOk();
		assertThat(send(ana, "GET", page, null)).bodyJson().extractingPath("$.members[*].item.id")
			.isEqualTo(List.of(one.toString(), two.toString(), better.toString()));
		assertThat(send(admin, "PUT", url, edit(false, better))).hasStatus(204);
		assertThat(send(ana, "GET", page, null)).bodyJson().extractingPath("$.set.total").isEqualTo(2);
		assertThat(jdbc.sql("SELECT count(*) FROM set_edits WHERE set_value LIKE :v").param("v", "%" + tag).query(Long.class).single())
			.isZero();
	}

	/** Con las series, igual: lo añadido va al final y lo quitado no vuelve (ADR-379). */
	@Test
	void theTeamCanChangeASeries() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn admin = auth.admin(jdbc);
		String tag = UUID.randomUUID().toString().substring(0, 8);
		UUID series = item("Serie " + tag);
		UUID first = item("A1 " + tag);
		UUID second = item("A2 " + tag);
		UUID film = item("A0 película " + tag);
		relation(first, series, "PART_OF", 1);
		relation(second, series, "PART_OF", 2);
		String url = "/api/v1/admin/sets/series:" + series + "/items";
		assertThat(send(admin, "PUT", url, edit(true, film))).hasStatus(204);
		assertThat(send(admin, "PUT", url, edit(false, first))).hasStatus(204);
		String hobby = jdbc.sql("SELECT h.slug FROM hobbies h JOIN items i ON i.hobby_id = h.id WHERE i.id = :i")
			.param("i", series)
			.query(String.class)
			.single();
		assertThat(send(ana, "GET", "/api/v1/hobbies/" + hobby + "/sets/series:" + series, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.members[*].item.id").isEqualTo(List.of(second.toString(), film.toString()));
			assertThat(json).extractingPath("$.members[*].added").isEqualTo(List.of(false, true));
		});
		assertThat(send(ana, "GET", "/api/v1/items/" + film + "/sets", null)).bodyJson().extractingPath("$[*].key")
			.isEqualTo(List.of("series:" + series));
		assertThat(send(admin, "PUT", url, edit(true, card("Carta " + tag, "Z", "Z", "1", "COMMON")))).hasStatus(400);
	}

	private static String edit(boolean included, UUID... ids) {
		return "{\"included\":" + included + ",\"itemIds\":[" + java.util.Arrays.stream(ids).map(i -> "\"" + i + "\"")
			.collect(java.util.stream.Collectors.joining(",")) + "]}";
	}

	/** El código no basta (ADR-185): la misma clave de antes abre la más grande, y cada una cuenta lo suyo. */
	@Test
	void expansionsSharingACodeAreNotMixed() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String tag = UUID.randomUUID().toString().substring(0, 8);
		String code = "S" + tag;
		UUID a = card("Uno " + tag, code, "Celebración " + tag, "1", "COMMON");
		card("Dos " + tag, code, "Celebración " + tag, "2", "COMMON");
		UUID classic = card("Tres " + tag, code, "Clásica " + tag, "1", "COMMON");
		UUID other = card("Cuatro " + tag, code, "Celebración " + tag, "3", "COMMON");
		jdbc.sql("UPDATE items SET attributes = attributes || '{\"game\": \"POKEMON\"}' WHERE id = :id")
			.param("id", other)
			.update();

		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets?q=" + tag, null)).bodyJson()
			.extractingPath("$.content[*].total")
			.asArray()
			.containsExactlyInAnyOrder(2, 1, 1);
		String classicKey = key("MAGIC~" + code + "~Clásica " + tag);
		assertThat(send(ana, "POST", "/api/v1/me/sets/" + classicKey + "/marks",
				"{\"itemIds\":[\"" + classic + "\"],\"owned\":true}")).bodyJson().satisfies(json -> {
					assertThat(json).extractingPath("$.owned").isEqualTo(1);
					assertThat(json).extractingPath("$.total").isEqualTo(1);
				});
		// Un enlace de antes: se sigue la de ahora, y con él también se deja de seguir
		String former = key(code);
		String now = key("MAGIC~" + code + "~Celebración " + tag);
		assertThat(send(ana, "GET", "/api/v1/hobbies/tcg/sets/" + former, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.set.key").isEqualTo(now);
			assertThat(json).extractingPath("$.members[0].item.id").isEqualTo(a.toString());
		});
		assertThat(send(ana, "PUT", "/api/v1/me/sets/" + former + "/follow", "{\"goal\":true}")).bodyJson()
			.extractingPath("$.follow.goal")
			.isEqualTo(true);
		assertThat(follows(ana)).containsExactly(now);
		send(ana, "DELETE", "/api/v1/me/sets/" + former + "/follow", null);
		assertThat(follows(ana)).isEmpty();
	}

	private List<String> follows(LoggedIn user) {
		return jdbc.sql("SELECT set_key FROM set_follows WHERE user_id = :u AND set_key LIKE 'card:%'")
			.param("u", userId(user))
			.query(String.class)
			.list();
	}

	private static String key(String value) {
		return "card:" + CARD_TYPE + ":"
				+ Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
	}

	private void assertCover(LoggedIn who, String code, UUID cover, boolean chosen) {
		String key = key(code);
		assertThat(send(who, "GET", "/api/v1/hobbies/tcg/sets/" + key, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.set.cover.id").isEqualTo(cover.toString());
			assertThat(json).extractingPath("$.coverChosen").isEqualTo(chosen);
		});
	}

	private UUID price(UUID card, String rarity, int cents) {
		jdbc.sql("""
				UPDATE items SET attributes = attributes || jsonb_build_object('rarityDetail', CAST(:r AS text), 'marketPrice',
				  jsonb_build_object('amount', CAST(:p AS integer), 'currency', 'EUR')) WHERE id = :id
				""").param("r", rarity).param("p", cents).param("id", card).update();
		return card;
	}

	/** «Listas» enseña todas las mías: también las vacías y las normales, con lo de ese hobby (ADR-177). */
	@Test
	void myPlainAndEmptyListsAreThereToo() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String tag = UUID.randomUUID().toString().substring(0, 8);
		UUID magic = card("Elfo " + tag, "L" + tag, "Listas " + tag, "1", "COMMON");
		UUID game = item("Juego " + tag);
		String empty = list(ana, "{\"name\":\"Vacía\",\"set\":true,\"hobby\":\"tcg\"}");
		String mixed = list(ana, "{\"name\":\"me falta\"}");
		String loose = list(ana, "{\"name\":\"Sin hobby ni nada\"}");
		send(ana, "PUT", "/api/v1/me/lists/" + mixed + "/items/" + magic, "{}");
		send(ana, "PUT", "/api/v1/me/lists/" + mixed + "/items/" + game, "{}");

		assertThat(send(ana, "GET", "/api/v1/me/sets?hobby=tcg&section=MAGIC", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[*].key").asArray()
				.contains("list:" + empty, "list:" + mixed)
				.doesNotContain("list:" + loose);
			assertThat(json).extractingPath("$[?(@.key=='list:" + mixed + "')].total").isEqualTo(List.of(1));
			assertThat(json).extractingPath("$[?(@.key=='list:" + mixed + "')].plain").isEqualTo(List.of(true));
			assertThat(json).extractingPath("$[?(@.key=='list:" + empty + "')].plain").isEqualTo(List.of(false));
		});
		// En otro juego, lo que no tiene nada de él no sale; la vacía, sí
		assertThat(send(ana, "GET", "/api/v1/me/sets?hobby=tcg&section=POKEMON", null)).bodyJson()
			.extractingPath("$[*].key").asArray().containsExactly("list:" + empty);
		assertThat(send(ana, "GET", "/api/v1/me/sets?hobby=gaming", null)).bodyJson()
			.extractingPath("$[*].key").asArray().containsExactly("list:" + mixed);
	}

	private String list(LoggedIn user, String json) {
		return JsonPath.read(body(send(user, "POST", "/api/v1/me/lists", json)), "$.id");
	}

	@Test
	void ownSetsAndSeries() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String tag = UUID.randomUUID().toString().substring(0, 8);
		UUID a = card("Uno " + tag, "A" + tag, "Set A " + tag, "1", "COMMON");
		UUID b = card("Dos " + tag, "B" + tag, "Set B " + tag, "1", "COMMON");

		// Un set propio necesita hobby
		assertThat(send(ana, "POST", "/api/v1/me/lists", "{\"name\":\"Mis dragones\",\"set\":true}")).hasStatus(400);
		String listId = JsonPath.read(body(send(ana, "POST", "/api/v1/me/lists",
				"{\"name\":\"Dragones-" + tag + "\",\"set\":true,\"hobby\":\"tcg\",\"visibility\":\"PRIVATE\"}")), "$.id");
		send(ana, "PUT", "/api/v1/me/lists/" + listId + "/items/" + a, "{}");
		send(ana, "PUT", "/api/v1/me/lists/" + listId + "/items/" + b, "{}");
		String key = "list:" + listId;
		price(a, "Rare Holo", 1250);
		assertThat(send(ana, "GET", "/api/v1/lists/" + listId, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.items[*].facts.set[0]")
				.isEqualTo(List.of("Set A " + tag, "Set B " + tag));
			assertThat(json).extractingPath("$.items[0].facts.marketPrice").isEqualTo(List.of("1250"));
			assertThat(json).doesNotHavePath("$.items[1].facts.marketPrice");
		});
		assertThat(send(ana, "GET", "/api/v1/me/lists", null)).bodyJson()
			.extractingPath("$[?(@.id=='" + listId + "')].set")
			.isEqualTo(List.of(true));
		assertThat(send(ana, "GET", "/api/v1/me/sets?hobby=tcg", null)).bodyJson()
			.extractingPath("$[?(@.key=='" + key + "')].total")
			.isEqualTo(List.of(2));
		// Privado: nadie más lo ve ni sale en Explorar
		assertThat(send(bob, "GET", "/api/v1/hobbies/tcg/sets/" + key, null)).hasStatus(404);
		assertThat(send(bob, "GET", "/api/v1/hobbies/tcg/sets?q=dragones-" + tag, null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);

		// Público: lo ve y lo puede seguir; marcar desde él añade a su propia colección
		send(ana, "PATCH", "/api/v1/me/lists/" + listId,
				"{\"name\":\"Dragones-" + tag + "\",\"visibility\":\"PUBLIC\",\"hobby\":\"tcg\"}");
		assertThat(send(bob, "GET", "/api/v1/hobbies/tcg/sets?q=dragones-" + tag, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.content[0].key").isEqualTo(key);
			assertThat(json).extractingPath("$.content[0].kind").isEqualTo("LIST");
			assertThat(json).extractingPath("$.content[0].owner").isEqualTo(ana.username());
		});
		assertThat(send(bob, "POST", "/api/v1/me/sets/" + key + "/marks",
				"{\"itemIds\":[\"" + a + "\"],\"owned\":true}")).bodyJson()
			.extractingPath("$.owned")
			.isEqualTo(1);

		// Series del catálogo (ADR-101) siguen siendo sets
		UUID saga = item("Saga " + tag);
		UUID one = item("Tomo 1 " + tag);
		UUID two = item("Tomo 2 " + tag);
		relation(one, saga, "PART_OF", 1);
		relation(saga, two, "CONTAINS", 2);
		send(ana, "PUT", "/api/v1/me/items/" + one, "{\"inCollection\":true}");
		assertThat(send(ana, "GET", "/api/v1/me/sets?hobby=gaming", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[?(@.key=='series:" + saga + "')].owned").isEqualTo(List.of(1));
			assertThat(json).extractingPath("$[?(@.key=='series:" + saga + "')].total").isEqualTo(List.of(2));
		});

		// Al dejar de ser un set, ya no sale
		send(ana, "PATCH", "/api/v1/me/lists/" + listId,
				"{\"name\":\"Dragones-" + tag + "\",\"hobby\":\"tcg\",\"set\":false}");
		assertThat(send(bob, "GET", "/api/v1/hobbies/tcg/sets/" + key, null)).hasStatus(404);
	}

	private UUID card(String title, String setCode, String setName, String number, String rarity) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED',
				       jsonb_build_object('game', 'MAGIC', 'setCode', :code, 'set', :set, 'collectorNumber', :num,
				                          'rarity', :rarity)
				FROM content_types t WHERE t.id = CAST(:type AS uuid)
				""")
			.param("id", id)
			.param("title", title)
			.param("slug", "set-" + id)
			.param("code", setCode)
			.param("set", setName)
			.param("num", number)
			.param("rarity", rarity)
			.param("type", CARD_TYPE)
			.update();
		return id;
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "ser-" + id).update();
		return id;
	}

	private void relation(UUID source, UUID target, String type, int order) {
		jdbc.sql("""
				INSERT INTO item_relations (id, source_item_id, target_item_id, relation_type, sort_order)
				VALUES (:id, :s, :t, :type, :o)
				""").param("id", UUID.randomUUID()).param("s", source).param("t", target).param("type", type)
			.param("o", order).update();
	}

	private List<String> types(LoggedIn who) {
		return JsonPath.read(body(send(who, "GET", "/api/v1/me/notifications", null)), "$.content[*].type");
	}

	private UUID userId(LoggedIn who) {
		return jdbc.sql("SELECT id FROM users WHERE email = :e").param("e", who.email()).query(UUID.class).single();
	}

	private static String body(MvcTestResult r) {
		try {
			return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (java.io.UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
		}
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "PATCH" -> mvc.patch().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request = request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
