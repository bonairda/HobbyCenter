package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;

/** Cartas por idioma, precio y edición, buscador y fecha de fin (ADR-186 a ADR-190). */
@IntegrationTest
class CardCollectionTests {

	static final String CARD = "01900000-0000-7000-8000-000000000902";

	static final String GAME = "01900000-0000-7000-8000-000000000702";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	Clock clock;

	private final String tag = UUID.randomUUID().toString().substring(0, 8);

	@Test
	void cardsKeepTheirLanguageAndAreFilteredByIt() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID a = card("Uno", "1", 2500);
		UUID b = card("Dos", "XQ72", 5);
		UUID c = card("Tres", "3", 900);
		UUID game = item(GAME, "Juego", "{}");
		// Tres copias apuntadas son al menos tres copias
		assertThat(send(ana, "PUT", "/me/items/" + a, "{\"inCollection\":true,\"languages\":{\"ES\":2,\"en\":1}}")).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.quantity").isEqualTo(3);
				assertThat(json).extractingPath("$.languages.EN").isEqualTo(1);
				assertThat(json).extractingPath("$.languageOptions").asArray().contains("ES", "JA");
			});
		send(ana, "PUT", "/me/items/" + b, "{\"inCollection\":true,\"quantity\":4}");
		send(ana, "PUT", "/me/items/" + c, "{\"inCollection\":true}");
		send(ana, "PUT", "/me/items/" + game, "{\"inCollection\":true,\"languages\":{\"ES\":1}}");
		assertThat(send(ana, "GET", "/me/items/" + game, null)).bodyJson().extractingPath("$.languages").asMap().isEmpty();
		assertThat(send(ana, "PATCH", "/me/items/" + a, "{\"languages\":{\"XX\":1}}")).hasStatus(400);

		assertThat(ids(ana, "&language=EN")).containsExactly(a.toString());
		assertThat(ids(ana, "&language=NONE")).containsExactlyInAnyOrder(b.toString(), c.toString());
		// Muchas a la vez: todas sus copias
		assertThat(send(ana, "POST", "/me/items/bulk",
				"{\"action\":\"LANGUAGE\",\"language\":\"ES\",\"itemIds\":[\"%s\",\"%s\",\"%s\"]}".formatted(b, c, game)))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.done").isEqualTo(2);
				assertThat(json).extractingPath("$.failures[0].error").isEqualTo("no-language");
			});
		assertThat(ids(ana, "&language=ES&sort=price")).containsExactly(a.toString(), c.toString(), b.toString());
		assertThat(send(ana, "GET", "/me/items/stats?hobby=tcg", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.byLanguage.ES").isEqualTo(3);
			assertThat(json).extractingPath("$.byLanguage.EN").isEqualTo(1);
			assertThat(json).doesNotHavePath("$.byLanguage.NONE");
		});
		// Con menos copias, menos idiomas; otro cambio no los toca
		assertThat(send(ana, "PATCH", "/me/items/" + b, "{\"quantity\":1}")).bodyJson().extractingPath("$.languages.ES").isEqualTo(1);
		assertThat(send(ana, "PATCH", "/me/items/" + b, "{\"notes\":\"x\"}")).bodyJson().extractingPath("$.languages.ES").isEqualTo(1);

		// Por expansión y número, y con su edición y precio; lo que vale céntimos, solo con enlace
		assertThat(ids(ana, "&q=Edición " + tag + " xq72")).containsExactly(b.toString());
		assertThat(send(ana, "GET", "/me/items?hobby=tcg&inCollection=true&sort=price", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.content[0].item.market.amountCents").isEqualTo(2500);
			assertThat(json).extractingPath("$.content[0].item.market.url").asString()
				.startsWith("https://www.cardmarket.com/").endsWith("/Pokemon/Products?idProduct=777");
			assertThat(json).extractingPath("$.content[0].item.detail").asString().startsWith("Edición " + tag + " #1");
			assertThat(json).extractingPath("$.content[2].item.market.amountCents").isNull();
			assertThat(json).extractingPath("$.content[2].item.market.url").isNotNull();
		});
	}

	@Test
	void theCatalogueSearchesByNumberOtherNamesAndWithTypos() {
		UUID cheap = card("Charizar" + tag, "199", 10);
		UUID dear = card("Charizar" + tag, "200", 90_000);
		assertThat(send(null, "GET", "/items?hobby=tcg&q=charizar" + tag + " 199", null)).bodyJson()
			.extractingPath("$.content[*].id").asArray().containsExactly(cheap.toString());
		assertThat(send(null, "GET", "/items?hobby=tcg&sort=price,desc&q=charizar" + tag, null)).bodyJson()
			.extractingPath("$.content[*].id").asArray().containsExactly(dear.toString(), cheap.toString());
		// Sin buscar, en las cartas lo que más vale va antes
		assertThat(send(null, "GET", "/items?hobby=tcg&size=100", null)).bodyJson()
			.extractingPath("$.content[*].id").asArray().contains(dear.toString());

		UUID game = item(GAME, "Robo Grande " + tag, "{\"aliases\":\"RGT" + tag + " Cinco\"}");
		assertThat(send(null, "GET", "/items?hobby=gaming&q=rgt" + tag, null)).bodyJson()
			.extractingPath("$.content[*].id").asArray().containsExactly(game.toString());
		assertThat(send(null, "GET", "/items/autocomplete?hobby=gaming&q=rgt" + tag, null)).bodyJson()
			.extractingPath("$[*].id").asArray().containsExactly(game.toString());
		UUID zelda = item(GAME, "Xenoblade Cronicas", "{}");
		assertThat(send(null, "GET", "/items/autocomplete?hobby=gaming&q=xenobalde", null)).bodyJson()
			.extractingPath("$[*].id").asArray().contains(zelda.toString());
	}

	@Test
	void finishingSomethingTodayKeepsTheDate() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID game = item(GAME, "Terminado", "{}");
		String today = LocalDate.now(clock).toString();
		assertThat(send(ana, "PATCH", "/me/items/" + game, "{\"trackingStatus\":\"COMPLETED\"}")).bodyJson()
			.extractingPath("$.finishedAt").isEqualTo(today);
		assertThat(send(ana, "PATCH", "/me/items/" + game, "{\"trackingStatus\":\"PLAYING\"}")).bodyJson()
			.extractingPath("$.finishedAt").isNull();
		assertThat(send(ana, "PATCH", "/me/items/" + game, "{\"trackingStatus\":\"COMPLETED\",\"finishedAt\":\"2020-02-03\"}"))
			.bodyJson().extractingPath("$.finishedAt").isEqualTo("2020-02-03");
		// De un fichero sin fecha no se inventa ninguna
		UUID imported = item(GAME, "Importado", "{}");
		assertThat(send(ana, "POST", "/me/items/import",
				"{\"rows\":[{\"itemId\":\"" + imported + "\",\"data\":{\"trackingStatus\":\"COMPLETED\"}}]}")).hasStatusOk();
		assertThat(send(ana, "GET", "/me/items/" + imported, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.trackingStatus").isEqualTo("COMPLETED");
			assertThat(json).extractingPath("$.finishedAt").isNull();
		});
	}

	/** Lo entregado no se queda en la base de datos (ADR-190). */
	@Test
	void deliveredEventsAreDeleted() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		send(ana, "PUT", "/me/items/" + item(GAME, "Evento", "{}"), "{\"inCollection\":true}");
		assertThat(jdbc.sql("SELECT count(*) FROM event_publication WHERE completion_date IS NOT NULL")
			.query(Long.class)
			.single()).isZero();
	}

	private List<String> ids(LoggedIn user, String filter) {
		return com.jayway.jsonpath.JsonPath.read(new String(
				send(user, "GET", "/me/items?hobby=tcg&inCollection=true" + filter, null).getMvcResult()
					.getResponse()
					.getContentAsByteArray(),
				java.nio.charset.StandardCharsets.UTF_8), "$.content[*].itemId");
	}

	private MvcTestResult send(LoggedIn user, String method, String uri, String json) {
		var request = mvc.method(org.springframework.http.HttpMethod.valueOf(method)).uri(java.net.URI.create(
				org.springframework.web.util.UriComponentsBuilder.fromUriString("/api/v1" + uri).build().encode().toString()));
		if (user != null) {
			request = request.header("Authorization", user.bearer());
		}
		return (json == null ? request : request.contentType("application/json").content(json)).exchange();
	}

	private UUID card(String title, String number, int cents) {
		return item(CARD, title, """
				{"game": "POKEMON", "setCode": "Q%s", "set": "Edición %s", "collectorNumber": "%s", "cardmarketId": "777",
				 "marketPrice": {"amount": %d, "currency": "EUR"}}""".formatted(tag, tag, number, cents));
	}

	private UUID item(String type, String title, String attributes) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes, search_vector)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED', CAST(:a AS jsonb),
				       setweight(to_tsvector('simple', hc_unaccent(lower(:title))), 'A')
				       || setweight(to_tsvector('simple', hc_unaccent(lower(concat_ws(' ', CAST(:a AS jsonb) ->> 'set',
				            CAST(:a AS jsonb) ->> 'collectorNumber', CAST(:a AS jsonb) ->> 'aliases')))), 'B')
				FROM content_types t WHERE t.id = CAST(:type AS uuid)
				""").param("id", id).param("title", title).param("slug", "cc-" + id).param("a", attributes).param("type", type).update();
		return id;
	}

}
