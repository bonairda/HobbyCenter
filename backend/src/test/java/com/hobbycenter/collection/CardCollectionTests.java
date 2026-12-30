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

	/** ADR-357: lo que sale de cada sobre queda apuntado, aunque luego se revise, y se corrige con la carta. */
	@Test
	void openedPacksStayInTheHistory() throws Exception {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		LoggedIn eva = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID a = card("Sobre", "21", 100);
		UUID b = card("Otra", "22", 100);
		UUID session = UUID.randomUUID();
		UUID[] scans = { UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID() };
		String body = "{\"id\":\"%s\",\"itemId\":\"%s\",\"sure\":true,\"session\":{\"id\":\"%s\",\"section\":\"POKEMON\",\"pack\":%d}}";
		for (int i = 0; i < 3; i++) {
			assertThat(send(ana, "POST", "/me/scans", body.formatted(scans[i], a, session, i == 2 ? 2 : 1))).hasStatusOk();
		}
		// Repetir el envío no la apunta dos veces
		send(ana, "POST", "/me/scans", body.formatted(scans[0], a, session, 1));
		send(ana, "POST", "/me/scans/reviewed", "{\"ids\":[\"%s\"]}".formatted(scans[0]));
		send(ana, "PATCH", "/me/scans", "{\"ids\":[\"%s\"],\"itemId\":\"%s\"}".formatted(scans[1], b));
		assertThat(send(ana, "GET", "/me/scan-sessions/" + session, null)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.session.opening").isEqualTo(true);
			assertThat(json).extractingPath("$.session.packs").isEqualTo(2);
			assertThat(json).extractingPath("$.cards[*].item.id").asArray().containsExactly(a.toString(), b.toString(), a.toString());
			assertThat(json).extractingPath("$.cards[*].pack").asArray().containsExactly(1, 1, 2);
			assertThat(json).extractingPath("$.cards[0].valueCents").isEqualTo(100);
			assertThat(json).extractingPath("$.session.valueCents").isEqualTo(300);
		});
		send(ana, "DELETE", "/me/scans/" + scans[2], null);
		assertThat(send(ana, "PUT", "/me/scan-sessions/" + session, "{\"name\":\" Navidad \",\"costCents\":500}")).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.name").isEqualTo("Navidad");
				assertThat(json).extractingPath("$.cards").isEqualTo(2);
			});
		assertThat(send(ana, "GET", "/me/scan-sessions?hobby=tcg&section=POKEMON", null)).bodyJson()
			.extractingPath("$.content[*].id").asArray().containsExactly(session.toString());
		assertThat(send(ana, "GET", "/me/scan-sessions?hobby=tcg&section=MAGIC", null)).bodyJson()
			.extractingPath("$.content").asArray().isEmpty();

		// De otra persona: ni se ve, ni se toca, ni se le puede meter una carta
		assertThat(send(eva, "GET", "/me/scan-sessions/" + session, null)).hasStatus(404);
		assertThat(send(eva, "PUT", "/me/scan-sessions/" + session, "{\"name\":\"x\"}")).hasStatus(404);
		send(eva, "DELETE", "/me/scan-sessions/" + session, null);
		assertThat(send(eva, "POST", "/me/scans", body.formatted(UUID.randomUUID(), a, session, 1))).hasStatusOk();
		assertThat(send(ana, "GET", "/me/scan-sessions/" + session, null)).bodyJson().extractingPath("$.cards").asArray().hasSize(2);

		// Borrar el recuerdo no quita las cartas
		send(ana, "DELETE", "/me/scan-sessions/" + session, null);
		assertThat(send(ana, "GET", "/me/scan-sessions/" + session, null)).hasStatus(404);
		assertThat(send(ana, "GET", "/me/items/" + a, null)).bodyJson().extractingPath("$.inCollection").isEqualTo(true);
	}

	@Test
	void scannedCardsEnterTheCollectionAndWaitForReview() throws Exception {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		LoggedIn eva = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID a = card("Escaneada", "11", 100);
		UUID b = card("Parecida", "12", 100);
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		UUID doubt = UUID.randomUUID();
		String body = "{\"id\":\"%s\",\"itemId\":\"%s\",\"alternatives\":[\"%s\"],\"language\":%s,\"condition\":\"NEAR_MINT\",\"sure\":true}";

		// El mismo envío repetido no añade otra copia; otra carta igual, sí
		for (int i = 0; i < 2; i++) {
			assertThat(send(ana, "POST", "/me/scans", body.formatted(first, a, b, "\"ES\""))).hasStatusOk().bodyJson().satisfies(json -> {
				assertThat(json).extractingPath("$.item.id").isEqualTo(a.toString());
				assertThat(json).extractingPath("$.language").isEqualTo("ES");
				assertThat(json).extractingPath("$.copies").isEqualTo(1);
			});
		}
		assertThat(send(ana, "POST", "/me/scans", body.formatted(second, a, b, "null"))).bodyJson().extractingPath("$.copies").isEqualTo(2);
		assertThat(send(ana, "GET", "/me/items/" + a, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.quantity").isEqualTo(2);
			assertThat(json).extractingPath("$.languages.ES").isEqualTo(1);
			assertThat(json).extractingPath("$.condition").isEqualTo("NEAR_MINT");
			assertThat(json).extractingPath("$.acquiredAt").isEqualTo(LocalDate.now(clock).toString());
		});
		assertThat(send(ana, "GET", "/me/items/ids", null)).bodyJson().extractingPath("$.toReview").asArray().containsExactly(a.toString());

		// Con dudas no entra en la colección hasta elegirla
		assertThat(send(ana, "POST", "/me/scans",
				"{\"id\":\"%s\",\"alternatives\":[\"%s\",\"%s\"],\"sure\":false,\"read\":\"Parecida · 12\",\"session\":{\"id\":\"%s\"}}"
					.formatted(doubt, b, a, doubt))).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.item").isNull();
			assertThat(json).extractingPath("$.alternatives[0].id").isEqualTo(b.toString());
			assertThat(json).extractingPath("$.alternatives[0].title").isEqualTo("Parecida");
			assertThat(json).extractingPath("$.read").isEqualTo("Parecida · 12");
		});
		// También queda en el historial, aunque falte decir cuál es
		assertThat(send(ana, "GET", "/me/scan-sessions/" + doubt, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.cards").asArray().hasSize(1);
			assertThat(json).extractingPath("$.cards[0].item").isNull();
			assertThat(json).extractingPath("$.cards[0].pending").isEqualTo(true);
			assertThat(json).extractingPath("$.cards[0].sure").isEqualTo(false);
		});
		assertThat(send(ana, "GET", "/me/items/" + b, null)).bodyJson().extractingPath("$.inCollection").isEqualTo(false);
		send(ana, "POST", "/me/scans/reviewed", "{\"ids\":[\"%s\"]}".formatted(doubt));
		assertThat(send(ana, "GET", "/me/scans?hobby=tcg", null)).bodyJson().extractingPath("$").asArray().hasSize(3);
		assertThat(send(ana, "GET", "/me/scans/count?hobby=tcg&section=POKEMON", null)).bodyJson().extractingPath("$.count").isEqualTo(3);
		assertThat(send(ana, "GET", "/me/scans/count?hobby=tcg&section=MAGIC", null)).bodyJson().extractingPath("$.count").isEqualTo(0);
		assertThat(send(ana, "PATCH", "/me/scans", "{\"ids\":[\"%s\"],\"itemId\":\"%s\",\"language\":\"JA\"}".formatted(doubt, b)))
			.bodyJson().extractingPath("$[0].copies").isEqualTo(1);
		assertThat(send(ana, "GET", "/me/items/" + b, null)).bodyJson().extractingPath("$.languages.JA").isEqualTo(1);
		// Elegida, ya no hay que preguntar por ella (ADR-377)
		assertThat(send(ana, "GET", "/me/scan-sessions/" + doubt, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.cards[0].item.id").isEqualTo(b.toString());
			assertThat(json).extractingPath("$.cards[0].sure").isEqualTo(true);
			assertThat(json).extractingPath("$.cards[0].pending").isEqualTo(true);
		});

		// El idioma se corrige solo en las copias escaneadas
		send(ana, "PATCH", "/me/scans", "{\"ids\":[\"%s\",\"%s\"],\"language\":\"EN\"}".formatted(first, second));
		assertThat(send(ana, "GET", "/me/items/" + a, null)).bodyJson().extractingPath("$.languages").asMap()
			.containsOnly(org.assertj.core.api.Assertions.entry("EN", 2));

		// Era la otra: sale una copia de una y entra en la otra
		send(ana, "PATCH", "/me/scans", "{\"ids\":[\"%s\"],\"itemId\":\"%s\"}".formatted(second, b));
		assertThat(send(ana, "GET", "/me/items/" + a, null)).bodyJson().extractingPath("$.quantity").isEqualTo(1);
		assertThat(send(ana, "GET", "/me/items/" + b, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.quantity").isEqualTo(2);
			assertThat(json).extractingPath("$.languages.EN").isEqualTo(1);
		});

		// Nadie más las ve ni las toca
		assertThat(send(eva, "GET", "/me/scans?hobby=tcg", null)).bodyJson().extractingPath("$").asArray().isEmpty();
		send(eva, "DELETE", "/me/scans/" + first, null);
		assertThat(send(eva, "POST", "/me/scans", body.formatted(first, a, b, "null"))).hasStatus(409);
		assertThat(send(eva, "GET", "/me/items/" + a, null)).bodyJson().extractingPath("$.inCollection").isEqualTo(false);

		// Deshacer dos veces quita una; revisada, se queda y pierde la marca
		send(ana, "DELETE", "/me/scans/" + second, null);
		send(ana, "DELETE", "/me/scans/" + second, null);
		assertThat(send(ana, "GET", "/me/items/" + b, null)).bodyJson().extractingPath("$.quantity").isEqualTo(1);
		send(ana, "POST", "/me/scans/reviewed", "{\"itemId\":\"%s\"}".formatted(a));
		assertThat(send(ana, "GET", "/me/items/ids", null)).bodyJson().extractingPath("$.toReview").asArray().containsExactly(b.toString());
		send(ana, "DELETE", "/me/scans/" + doubt, null);
		assertThat(send(ana, "GET", "/me/items/" + b, null)).bodyJson().extractingPath("$.inCollection").isEqualTo(false);

		// Dos cartas iguales leídas a la vez son dos copias
		var threads = new java.util.ArrayList<Thread>();
		for (int i = 0; i < 4; i++) {
			threads.add(Thread.ofVirtual().start(() -> send(ana, "POST", "/me/scans", body.formatted(UUID.randomUUID(), b, a, "\"ES\""))));
		}
		for (Thread t : threads) {
			t.join();
		}
		assertThat(send(ana, "GET", "/me/items/" + b, null)).bodyJson().extractingPath("$.quantity").isEqualTo(4);

		// Dada por buena, la tanda lo sabe: en otra pantalla ya no se pregunta por ella (ADR-377)
		UUID last = UUID.randomUUID();
		send(ana, "POST", "/me/scans", "{\"id\":\"%s\",\"itemId\":\"%s\",\"alternatives\":[],\"sure\":false,\"session\":{\"id\":\"%s\"}}"
			.formatted(last, b, last));
		String card = "$.cards[0].pending";
		assertThat(send(ana, "GET", "/me/scan-sessions/" + last, null)).bodyJson().extractingPath(card).isEqualTo(true);
		send(ana, "POST", "/me/scans/reviewed", "{\"ids\":[\"%s\"]}".formatted(last));
		assertThat(send(ana, "GET", "/me/scan-sessions/" + last, null)).bodyJson().extractingPath(card).isEqualTo(false);
	}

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
