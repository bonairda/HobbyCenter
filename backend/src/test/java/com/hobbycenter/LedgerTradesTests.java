package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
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

/** Intercambios, compras conjuntas, precio por idioma y preferencias (ADR-203 a ADR-206). */
@IntegrationTest
class LedgerTradesTests {

	private static final String CARD = "01900000-0000-7000-8000-000000000902";

	private static final String MINE = "/api/v1/me/ledger";

	private static final String CENTS = "UPDATE items SET attributes = jsonb_set(attributes, '{marketPrice,amount}', to_jsonb(CAST(:c AS int))) WHERE id = :id";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	private final LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);

	@Test
	void aTradeKeepsItsPricesAndFollowsTheMarket() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID mine = card("Doy", 1000);
		UUID theirs = card("Recibo", 2000);
		ok(send(ana, "PUT", "/api/v1/me/items/" + mine, "{\"inCollection\":true,\"quantity\":2,\"languages\":{\"ES\":2}}"));

		String created = body(send(ana, "POST", MINE + "/trades", """
				{"place":"Feria","person":"Leo","givenCashCents":500,"inAccounts":true,"updateCollection":true,"lines":[
				 {"side":"GIVEN","itemId":"%s","language":"es"},{"side":"RECEIVED","itemId":"%s","language":"JA"}]}
				""".formatted(mine, theirs)));
		String id = JsonPath.read(created, "$.id");
		assertThat((int) JsonPath.read(created, "$.givenCents")).isEqualTo(1500);
		assertThat((int) JsonPath.read(created, "$.receivedCents")).isEqualTo(2000);
		assertThat((int) JsonPath.read(created, "$.differenceCents")).isEqualTo(500);
		assertThat((String) JsonPath.read(created, "$.tradedOn")).isEqualTo(today.toString());

		// La colección cambia, con el idioma de cada copia
		assertThat(send(ana, "GET", "/api/v1/me/items/" + mine, null)).bodyJson().extractingPath("$.languages.ES").isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/items/" + theirs, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.inCollection").isEqualTo(true);
			assertThat(json).extractingPath("$.languages.JA").isEqualTo(1);
			assertThat(json).extractingPath("$.purchasePriceCents").isEqualTo(2000);
		});
		// Y las cuentas: el balance es el dinero que ha puesto
		assertThat(send(ana, "GET", MINE + "/report", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.soldCents").isEqualTo(1500);
			assertThat(json).extractingPath("$.boughtCents").isEqualTo(2000);
			assertThat(json).extractingPath("$.balanceCents").isEqualTo(-500);
		});

		// Sube lo recibido: lo de ese día no se toca, lo de ahora sí
		jdbc.sql(CENTS).param("c", 3000).param("id", theirs).update();
		jdbc.sql("UPDATE ledger_trades SET traded_on = traded_on - 10 WHERE id = :id").param("id", UUID.fromString(id)).update();
		jdbc.sql("INSERT INTO item_price_days (item_id, day, currency, price_cents) VALUES (:i, :d, 'EUR', 800)")
			.param("i", mine)
			.param("d", today.minusDays(4))
			.update();
		assertThat(send(ana, "GET", MINE + "/trades?q=feria", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.content[0].differenceCents").isEqualTo(500);
			assertThat(json).extractingPath("$.content[0].received[0].unitCents").isEqualTo(2000);
			assertThat(json).extractingPath("$.content[0].received[0].unitNowCents").isEqualTo(3000);
			assertThat(json).extractingPath("$.content[0].differenceNowCents").isEqualTo(1500);
		});
		assertThat(send(ana, "GET", MINE + "/trades/stats", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.differenceCents").isEqualTo(500);
			assertThat(json).extractingPath("$.differenceNowCents").isEqualTo(1500);
		});
		String history = body(send(ana, "GET", MINE + "/trades/" + id + "/history", null));
		assertThat(JsonPath.<List<Integer>>read(history, "$[*].givenCents")).containsExactly(1500, 1300, 1500);
		assertThat(JsonPath.<List<Integer>>read(history, "$[*].receivedCents")).containsExactly(2000, 2000, 3000);

		// Al corregirlo se conserva lo guardado; lo de otra persona no se ve ni se toca
		String line = JsonPath.read(created, "$.received[0].id");
		String given = JsonPath.read(created, "$.given[0].id");
		String fixed = """
				{"place":"Otra feria","givenCashCents":500,"lines":[{"id":"%s","side":"GIVEN","itemId":"%s","unitCents":1000},
				 {"id":"%s","side":"RECEIVED","itemId":"%s","unitCents":2200}]}""".formatted(given, mine, line, theirs);
		assertThat(send(bob, "PUT", MINE + "/trades/" + id, fixed)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(bob, "GET", MINE + "/trades/" + id + "/history", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(bob, "DELETE", MINE + "/trades/" + id, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, "PUT", MINE + "/trades/" + id, fixed)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.received[0].unitCents").isEqualTo(2200);
			assertThat(json).extractingPath("$.received[0].unitNowCents").isEqualTo(3300);
			assertThat(json).extractingPath("$.inAccounts").isEqualTo(false);
		});
		assertThat(send(ana, "GET", MINE + "/lots", null)).bodyJson().extractingPath("$.totalElements").isEqualTo(0);
		assertThat(send(ana, "DELETE", MINE + "/trades/" + id, null)).hasStatus(HttpStatus.NO_CONTENT);
	}

	/** Un lado solo con dinero: varias cartas vendidas o compradas de una vez (ADR-276). */
	@Test
	void oneSideCanBeOnlyMoney() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID one = card("Cara", 3000);
		UUID two = card("Barata", 1000);
		String bought = body(send(ana, "POST", MINE + "/trades", """
				{"givenCashCents":2000,"inAccounts":true,"updateCollection":true,"lines":[
				 {"side":"RECEIVED","itemId":"%s"},{"side":"RECEIVED","itemId":"%s"}]}""".formatted(one, two)));
		assertThat((int) JsonPath.read(bought, "$.differenceCents")).isEqualTo(2000);
		// Lo pagado de verdad, no lo que valen
		assertThat(send(ana, "GET", "/api/v1/me/items/" + one, null)).bodyJson().extractingPath("$.purchasePriceCents").isEqualTo(1500);
		assertThat(send(ana, "GET", MINE + "/report", null)).bodyJson().extractingPath("$.boughtCents").isEqualTo(2000);

		// Se venden las dos y algo sin precio, por un importe
		String sold = body(send(ana, "POST", MINE + "/trades", """
				{"receivedCashCents":3000,"inAccounts":true,"updateCollection":true,"lines":[{"side":"GIVEN","itemId":"%s"},
				 {"side":"GIVEN","itemId":"%s"},{"side":"GIVEN","title":"Funda"}]}""".formatted(one, two)));
		assertThat((int) JsonPath.read(sold, "$.unpriced")).isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/items/" + one, null)).bodyJson().extractingPath("$.inCollection").isEqualTo(false);
		assertThat(send(ana, "GET", MINE + "/report", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.soldCents").isEqualTo(3000);
			assertThat(json).extractingPath("$.balanceCents").isEqualTo(1000);
		});
		// Al borrarla, lo comprado vuelve a estar sin vender
		String id = JsonPath.read(sold, "$.id");
		assertThat(send(ana, "DELETE", MINE + "/trades/" + id, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "GET", MINE + "/report", null)).bodyJson().extractingPath("$.balanceCents").isEqualTo(-2000);

		// El dinero tiene que ir en el otro lado
		assertThat(send(ana, "POST", MINE + "/trades",
				"{\"givenCashCents\":500,\"lines\":[{\"side\":\"GIVEN\",\"title\":\"Sola\"}]}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
	}

	/** A qué porcentaje de su valor se compra, se vende y se cambia (ADR-295), y siempre por hobby (ADR-297). */
	@Test
	void whatItWasWorthIsKeptAndEveryHobbyGoesApart() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID card = card("Cien", 10000);
		String lot = body(send(ana, "POST", MINE + "/lots",
				"{\"itemId\":\"%s\",\"quantity\":2,\"buyCents\":14000,\"language\":\"es\",\"currency\":\"EUR\",\"updateCollection\":true}"
					.formatted(card)));
		assertThat((int) JsonPath.read(lot, "$.buyValueCents")).isEqualTo(20000);
		assertThat((String) JsonPath.read(lot, "$.language")).isEqualTo("ES");

		// Vender una sin decir lo que costó gasta la que ya estaba apuntada, no apunta otra
		String sold = body(send(ana, "POST", MINE + "/lots",
				"{\"itemId\":\"%s\",\"sellCents\":8000,\"language\":\"ES\",\"currency\":\"EUR\",\"note\":\"Feria\"}".formatted(card)));
		assertThat((int) JsonPath.read(sold, "$.sellValueCents")).isEqualTo(10000);
		assertThat((int) JsonPath.read(sold, "$.buyCents")).isEqualTo(7000);
		assertThat((int) JsonPath.read(sold, "$.buyValueCents")).isEqualTo(10000);
		assertThat((String) JsonPath.read(sold, "$.note")).isEqualTo("Feria");
		assertThat(send(ana, "GET", MINE + "/lots", null)).bodyJson().extractingPath("$.totalElements").isEqualTo(2);

		// Lo que valía aquel día se queda aunque el precio cambie y se corrija lo cobrado
		jdbc.sql(CENTS).param("c", 30000).param("id", card).update();
		assertThat(send(ana, "PUT", MINE + "/lots/" + JsonPath.read(sold, "$.id"),
				"{\"itemId\":\"%s\",\"buyCents\":7000,\"sellCents\":9000,\"language\":\"ES\",\"currency\":\"EUR\"}".formatted(card)))
			.bodyJson()
			.extractingPath("$.sellValueCents")
			.isEqualTo(10000);
		// Algo sin precio, con lo que dice quien lo vende
		ok(send(ana, "POST", MINE + "/lots", "{\"title\":\"Funda\",\"sellCents\":500,\"valueCents\":1000,\"currency\":\"EUR\"}"));
		String cards = jdbc.sql("SELECT h.slug FROM hobbies h JOIN items i ON i.hobby_id = h.id WHERE i.id = :i")
			.param("i", card)
			.query(String.class)
			.single();
		assertThat(send(ana, "GET", MINE + "/stats?hobby=" + cards, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.soldPricedCents").isEqualTo(9000);
			assertThat(json).extractingPath("$.soldValueCents").isEqualTo(10000);
			assertThat(json).extractingPath("$.boughtPricedCents").isEqualTo(14000);
			assertThat(json).extractingPath("$.boughtValueCents").isEqualTo(20000);
		});
		assertThat(send(ana, "GET", MINE + "/report?hobby=general", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.soldPricedCents").isEqualTo(500);
			assertThat(json).extractingPath("$.moves[0].valueCents").isEqualTo(1000);
		});
		String hobbies = body(send(ana, "GET", MINE + "/hobbies", null));
		assertThat(JsonPath.<List<Integer>>read(hobbies, "$[?(@.hobby == '" + cards + "')].count")).containsExactly(2);
		assertThat(JsonPath.<List<Integer>>read(hobbies, "$[*].count")).containsExactlyInAnyOrder(2, 1);

		// Sin nada apuntado, se empieza por donde se tiene algo
		LoggedIn eva = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		ok(send(eva, "PATCH", "/api/v1/me/items/" + card, "{\"inCollection\":true}"));
		assertThat(send(eva, "GET", MINE + "/hobbies", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].hobby").isEqualTo(cards);
			assertThat(json).extractingPath("$[0].count").isEqualTo(0);
		});

		// Un intercambio: doy 100 y 40 € por algo que vale 200 → 70 %
		UUID mine = card("Doy cien", 10000);
		UUID theirs = card("Vale doscientos", 20000);
		ok(send(ana, "POST", MINE + "/trades", """
				{"givenCashCents":4000,"currency":"EUR","lines":[{"side":"GIVEN","itemId":"%s"},{"side":"RECEIVED","itemId":"%s"}]}
				""".formatted(mine, theirs)));
		assertThat(send(ana, "GET", MINE + "/trades/stats?hobby=" + cards, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.paidCents").isEqualTo(14000);
			assertThat(json).extractingPath("$.gotCents").isEqualTo(20000);
		});
		// Y otro en el que me dan dinero: 185 € y una de 10 céntimos por lo que vale 244,25 (ADR-323)
		ok(send(ana, "POST", MINE + "/trades", """
				{"receivedCashCents":18500,"currency":"EUR","lines":[{"side":"GIVEN","itemId":"%s"},{"side":"RECEIVED","itemId":"%s"}]}
				""".formatted(card("Lote", 24425), card("Suelta", 10))));
		assertThat(send(ana, "GET", MINE + "/trades/stats?hobby=" + cards, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.paidCents").isEqualTo(14000);
			assertThat(json).extractingPath("$.soldCents").isEqualTo(18510);
			assertThat(json).extractingPath("$.soldValueCents").isEqualTo(24425);
		});
		assertThat(send(ana, "GET", MINE + "/trades?hobby=general", null)).bodyJson().extractingPath("$.totalElements").isEqualTo(0);
		assertThat(body(send(ana, "GET", MINE + "/hobbies?trades=true", null))).contains(cards);
	}

	@Test
	void anOldTradeUsesThePriceOfThatDayAndBothSidesAreNeeded() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID card = card("Antigua", 5000);
		jdbc.sql("INSERT INTO item_price_days (item_id, day, currency, price_cents) VALUES (:i, :a, 'EUR', 1200), (:i, :b, 'EUR', 4000)")
			.param("i", card)
			.param("a", today.minusDays(40))
			.param("b", today.minusDays(5))
			.update();
		assertThat(send(ana, "POST", MINE + "/trades", "{\"lines\":[{\"side\":\"GIVEN\",\"title\":\"Sola\"}]}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		String unpriced = "{\"tradedOn\":\"%s\",\"inAccounts\":%s,\"lines\":[{\"side\":\"GIVEN\",\"title\":\"Funda\"},{\"side\":\"RECEIVED\",\"itemId\":\"%s\"}]}";
		assertThat(send(ana, "POST", MINE + "/trades", unpriced.formatted(today.minusDays(30), true, card)))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "POST", MINE + "/trades", unpriced.formatted(today.minusDays(30), false, card))).hasStatus(201)
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.received[0].unitCents").isEqualTo(1200);
				assertThat(json).extractingPath("$.received[0].unitNowCents").isEqualTo(5000);
				assertThat(json).extractingPath("$.differenceCents").isNull();
				assertThat(json).extractingPath("$.unpriced").isEqualTo(1);
			});
	}

	@Test
	void languagePricesFollowTheCardAndCountInTheCollection() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		LoggedIn bob = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID card = card("Por idioma", 1000);
		String prices = "/api/v1/me/items/" + card + "/language-prices";
		ok(send(ana, "PUT", "/api/v1/me/items/" + card, "{\"inCollection\":true,\"quantity\":3,\"languages\":{\"ES\":2,\"EN\":1}}"));
		assertThat(send(ana, "PUT", prices + "/xx", "{\"cents\":800}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "PUT", prices + "/es", "{\"cents\":800}")).hasStatus(HttpStatus.NO_CONTENT);
		jdbc.sql(CENTS).param("c", 1500).param("id", card).update();
		assertThat(send(ana, "GET", prices, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].cents").isEqualTo(800);
			assertThat(json).extractingPath("$[0].nowCents").isEqualTo(1200);
		});
		// A los demás les sale lo mismo, sin apuntarlo (ADR-223)
		assertThat(send(bob, "GET", prices, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].origin").isEqualTo("SHARED");
			assertThat(json).extractingPath("$[0].nowCents").isEqualTo(1200);
		});
		assertThat(send(ana, "GET", "/api/v1/me/items/value", null)).bodyJson().extractingPath("$.valueCents").isEqualTo(1200 * 2 + 1500);
		assertThat(send(ana, "GET", MINE + "/quotes?itemIds=" + card, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].unitCents").isEqualTo(1500);
			assertThat(json).extractingPath("$[0].languages.ES").isEqualTo(1200);
		});
		assertThat(send(ana, "PUT", prices + "/ES", "{}")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "GET", prices, null)).bodyJson().extractingPath("$.length()").isEqualTo(0);
	}

	@Test
	void theRestOfTheExpansionIsEstimatedInThatLanguage() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String set = "Set-" + UUID.randomUUID();
		String notes = "/api/v1/me/items/%s/language-prices";
		UUID mine = inSet(card("Sin apuntar", 5000), set);
		ok(send(bob, "PUT", "/api/v1/me/items/" + mine, "{\"inCollection\":true,\"quantity\":2,\"languages\":{\"KO\":1}}"));
		// Al 60 %, al 50 % y al 70 %, y una errata que no cuenta
		for (int cents : new int[] { 600, 500, 700 }) {
			assertThat(send(bob, "GET", notes.formatted(mine), null)).bodyJson().extractingPath("$.length()").isEqualTo(0);
			UUID other = inSet(card("Apuntada", 1000), set);
			assertThat(send(ana, "PUT", notes.formatted(other) + "/KO", "{\"cents\":" + cents + "}")).hasStatus(HttpStatus.NO_CONTENT);
		}
		UUID typo = inSet(card("Errata", 1000), set);
		assertThat(send(ana, "PUT", notes.formatted(typo) + "/KO", "{\"cents\":900000}")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "GET", notes.formatted(mine), null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.length()").isEqualTo(1);
			assertThat(json).extractingPath("$[0].origin").isEqualTo("ESTIMATED");
			assertThat(json).extractingPath("$[0].basedOn").isEqualTo(3);
			assertThat(json).extractingPath("$[0].nowCents").isEqualTo(3000);
		});
		assertThat(send(bob, "GET", "/api/v1/me/items/value", null)).bodyJson().extractingPath("$.valueCents").isEqualTo(3000 + 5000);
		// Lo que apunta uno manda
		assertThat(send(bob, "PUT", notes.formatted(mine) + "/KO", "{\"cents\":4000}")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "GET", notes.formatted(mine), null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].origin").isEqualTo("MINE");
			assertThat(json).extractingPath("$[0].nowCents").isEqualTo(4000);
		});
	}

	@Test
	void preferencesFillInWhatIsNotSaid() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID one = card("Una", 3000);
		UUID two = card("Otra", 1000);
		String url = "/api/v1/me/record-preferences";
		assertThat(send(ana, "GET", url, null)).bodyJson().extractingPath("$.currency").isEqualTo("EUR");
		assertThat(send(ana, "PUT", url, "{\"currency\":\"XXX\",\"splitBy\":\"VALUE\"}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "PUT", url, "{\"currency\":\"USD\",\"cardLanguage\":\"ja\",\"splitBy\":\"EQUAL\"}")).bodyJson()
			.extractingPath("$.cardLanguage")
			.isEqualTo("JA");

		// Las cartas que se añaden van en su idioma
		ok(send(ana, "PATCH", "/api/v1/me/items/" + one, "{\"inCollection\":true}"));
		assertThat(send(ana, "PATCH", "/api/v1/me/items/" + one, "{\"quantity\":3}")).bodyJson()
			.extractingPath("$.languages.JA")
			.isEqualTo(3);

		// Una compra conjunta: cada cosa con su parte, unidas y en su moneda
		String bought = body(send(ana, "POST", MINE + "/purchases", """
				{"note":"Lote","updateCollection":true,"lines":[{"itemId":"%s","buyCents":3000,"quantity":2,"language":"ES"},
				 {"itemId":"%s","buyCents":1000},{"title":"Fundas","buyCents":250}]}""".formatted(one, two)));
		String purchase = JsonPath.read(bought, "$[0].purchaseId");
		assertThat(JsonPath.<List<String>>read(bought, "$[*].currency")).containsOnly("USD");
		assertThat(send(ana, "GET", MINE + "/lots?purchase=" + purchase, null)).bodyJson().extractingPath("$.totalElements").isEqualTo(3);
		assertThat(send(ana, "GET", "/api/v1/me/items/" + one, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.quantity").isEqualTo(5);
			assertThat(json).extractingPath("$.languages.ES").isEqualTo(2);
		});
		assertThat(send(ana, "GET", "/api/v1/me/items/" + two, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.purchasePriceCents").isEqualTo(1000);
			assertThat(json).extractingPath("$.currency").isEqualTo("USD");
		});

		// En dólares, si se sabe el cambio
		jdbc.sql("INSERT INTO exchange_rates VALUES ('USD', 1.25, now()) ON CONFLICT (currency) DO UPDATE SET per_euro = 1.25").update();
		assertThat(send(ana, "GET", MINE + "/quotes?itemIds=" + two, null)).bodyJson().extractingPath("$[0].unitCents").isEqualTo(1250);
	}

	@Test
	void aTradeClosedInTheMarketIsNotedForBoth() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID hers = card("De Ana", 1000);
		UUID his = card("De Bob", 1800);
		ok(send(ana, "PUT", "/api/v1/me/items/" + hers, "{\"inCollection\":true}"));
		ok(send(bob, "PUT", "/api/v1/me/items/" + his, "{\"inCollection\":true}"));
		String m = "/api/v1/marketplace/";
		String listing = JsonPath.read(body(send(ana, "POST", m + "listings",
				"{\"itemId\":\"%s\",\"type\":\"TRADE\",\"shipping\":[\"IN_PERSON\"]}".formatted(hers))), "$.id");
		String offer = JsonPath.read(body(send(bob, "POST", m + "listings/" + listing + "/offers",
				"{\"offeredItemIds\":[\"%s\"]}".formatted(his))), "$.id");
		String tx = JsonPath.read(body(send(ana, "POST", m + "offers/" + offer + "/accept", null)), "$.transactionId");
		ok(send(bob, "POST", m + "transactions/" + tx + "/complete", null));
		assertThat(send(ana, "GET", MINE + "/trades", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.content[0].automatic").isEqualTo(true);
			assertThat(json).extractingPath("$.content[0].person").isEqualTo("@" + bob.username());
			assertThat(json).extractingPath("$.content[0].differenceCents").isEqualTo(800);
		});
		assertThat(send(bob, "GET", MINE + "/trades", null)).bodyJson().extractingPath("$.content[0].differenceCents").isEqualTo(-800);
	}

	/** Lo que se apuntó sin estar en el catálogo se enlaza cuando llega, de una vez (ADR-355). */
	@Test
	void whatWasNotInTheCatalogIsLinkedLater() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String name = "Rarísima " + UUID.randomUUID();
		String lot = "{\"title\":\"%s\",\"hobby\":\"tcg\",\"quantity\":%d,\"buyCents\":600%s}";
		body(send(ana, "POST", MINE + "/lots", lot.formatted(name, 2, "")));
		body(send(ana, "POST", MINE + "/lots", lot.formatted(name.toUpperCase(), 1, ",\"sellCents\":900")));
		body(send(bob, "POST", MINE + "/lots", lot.formatted(name, 1, "")));
		body(send(ana, "POST", MINE + "/trades", """
				{"receivedCashCents":100,"lines":[{"side":"GIVEN","title":"%s","hobby":"tcg","unitCents":500}]}""".formatted(name)));

		String list = MINE + "/lots?hobby=tcg&unlinked=true";
		String before = body(send(ana, "GET", list, null));
		assertThat((Integer) JsonPath.read(before, "$.totalElements")).isEqualTo(2);
		assertThat((List<?>) JsonPath.read(before, "$.content[*].match.itemId")).isEmpty();

		// Llega al catálogo con el mismo nombre: se propone
		UUID item = card("X", 1000);
		jdbc.sql("UPDATE items SET title = :t WHERE id = :id").param("t", name).param("id", item).update();
		assertThat((List<?>) JsonPath.read(body(send(ana, "GET", list, null)), "$.content[*].match.itemId"))
			.isEqualTo(List.of(item.toString(), item.toString()));

		String link = "{\"title\":\"%s\",\"hobby\":\"tcg\",\"itemId\":\"%s\",\"updateCollection\":true}".formatted(name, item);
		String done = body(send(ana, "POST", MINE + "/link", link));
		assertThat((Integer) JsonPath.read(done, "$.linked")).isEqualTo(3);
		assertThat((String) JsonPath.read(done, "$.hobby")).isEqualTo("tcg");
		// A la colección, solo lo que no se ha vendido; y no dos veces
		String owned = body(send(ana, "GET", "/api/v1/me/items/" + item, null));
		assertThat((Integer) JsonPath.read(owned, "$.quantity")).isEqualTo(2);
		assertThat(send(ana, "POST", MINE + "/link", link)).hasStatus(404);

		assertThat((Integer) JsonPath.read(body(send(ana, "GET", list, null)), "$.totalElements")).isZero();
		String lots = body(send(ana, "GET", MINE + "/lots?hobby=tcg", null));
		assertThat((List<?>) JsonPath.read(lots, "$.content[*].itemId")).hasSize(2);
		assertThat((List<?>) JsonPath.read(lots, "$.content[?(@.soldOn == null)].valueCents")).isEqualTo(List.of(2000));
		String trade = body(send(ana, "GET", MINE + "/trades", null));
		assertThat((String) JsonPath.read(trade, "$.content[0].given[0].itemId")).isEqualTo(item.toString());
		assertThat((Integer) JsonPath.read(trade, "$.content[0].given[0].unitCents")).isEqualTo(500);
		// Lo de otra persona no se toca
		assertThat((Integer) JsonPath.read(body(send(bob, "GET", MINE + "/stats?hobby=tcg", null)), "$.unlinked")).isEqualTo(1);
	}

	private void ok(MvcTestResult r) {
		assertThat(r.getResponse().getStatus()).as(r.toString()).isLessThan(300);
	}

	private String body(MvcTestResult r) {
		ok(r);
		return AuthTestSupport.contentOf(r.getResponse());
	}

	private UUID inSet(UUID card, String set) {
		jdbc.sql("UPDATE items SET attributes = jsonb_set(attributes, '{set}', to_jsonb(CAST(:s AS text))) WHERE id = :id")
			.param("s", set)
			.param("id", card)
			.update();
		return card;
	}

	private UUID card(String title, int cents) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED',
				       jsonb_build_object('game', 'POKEMON', 'set', 'Set', 'collectorNumber', '1',
				                          'marketPrice', jsonb_build_object('amount', CAST(:c AS int), 'currency', 'EUR'))
				FROM content_types t WHERE t.id = CAST(:type AS uuid)
				""")
			.param("id", id)
			.param("title", title + " " + id)
			.param("slug", "lt-" + id)
			.param("c", cents)
			.param("type", CARD)
			.update();
		return id;
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = mvc.method(org.springframework.http.HttpMethod.valueOf(method))
			.uri(uri)
			.header(HttpHeaders.AUTHORIZATION, who.bearer());
		return (json == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(json)).exchange();
	}

}
