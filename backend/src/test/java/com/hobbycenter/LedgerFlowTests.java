package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/** Compras y ventas de personas y tiendas (ADR-197). */
@IntegrationTest
class LedgerFlowTests {

	private static final String GAME_TYPE = "01900000-0000-7000-8000-000000000702";

	private static final String MINE = "/api/v1/me/ledger";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void buyingAndSellingAddsUp() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String today = LocalDate.now(java.time.ZoneOffset.UTC).toString();

		// Sin día de compra, el de hoy
		String box = add(ana, MINE, "{\"title\":\"Caja de sobres\",\"hobby\":\"gaming\",\"quantity\":3,\"buyCents\":1000}");
		assertThat((String) JsonPath.read(box, "$.boughtOn")).isEqualTo(today);
		assertThat((String) JsonPath.read(box, "$.hobby")).isEqualTo("gaming");
		String id = JsonPath.read(box, "$.id");

		// Se vende una de tres: se separa con su parte de lo que costó, y lo que no es exacto no se pierde
		assertThat(send(ana, HttpMethod.POST, MINE + "/lots/" + id + "/sell",
				"{\"quantity\":1,\"sellCents\":900,\"costsCents\":100}"))
			.hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.quantity").isEqualTo(1);
				assertThat(json).extractingPath("$.buyCents").isEqualTo(333);
				assertThat(json).extractingPath("$.profitCents").isEqualTo(467);
				assertThat(json).extractingPath("$.soldOn").isEqualTo(today);
			});
		assertThat(send(ana, HttpMethod.POST, MINE + "/lots/" + id + "/sell", "{\"quantity\":3,\"sellCents\":1}"))
			.hasStatus(HttpStatus.BAD_REQUEST);

		// Vendido con pérdidas y vendido sin saber lo que costó
		add(ana, MINE, "{\"title\":\"Carta cara\",\"buyCents\":5000,\"boughtOn\":\"2024-03-01\",\"sellCents\":2000,\"soldOn\":\"2024-05-10\"}");
		add(ana, MINE, "{\"title\":\"Regalo\",\"sellCents\":700}");
		assertThat(send(ana, HttpMethod.POST, MINE + "/lots",
				"{\"title\":\"Al revés\",\"buyCents\":1,\"boughtOn\":\"2024-05-01\",\"sellCents\":1,\"soldOn\":\"2024-04-01\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, HttpMethod.POST, MINE + "/lots", "{\"buyCents\":1}")).hasStatus(HttpStatus.BAD_REQUEST);

		assertThat(send(ana, HttpMethod.GET, MINE + "/stats", null)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.currency").isEqualTo("EUR");
			assertThat(json).extractingPath("$.spentCents").isEqualTo(6000);
			assertThat(json).extractingPath("$.incomeCents").isEqualTo(800 + 2000 + 700);
			assertThat(json).extractingPath("$.profitCents").isEqualTo(467 - 3000);
			assertThat(json).extractingPath("$.won").isEqualTo(1);
			assertThat(json).extractingPath("$.lost").isEqualTo(1);
			assertThat(json).extractingPath("$.unknownCost").isEqualTo(1);
			assertThat(json).extractingPath("$.openUnits").isEqualTo(2);
			assertThat(json).extractingPath("$.openCents").isEqualTo(667);
			assertThat(json).extractingPath("$.months.length()").isEqualTo(12);
			assertThat(json).extractingPath("$.months[11].profitCents").isEqualTo(467);
			// En lo que más se ha ganado o perdido, primero; lo que no se sabe lo que costó, no sale
			assertThat(json).extractingPath("$.soldMoves[*].title").isEqualTo(List.of("Carta cara", "Caja de sobres"));
			assertThat(json).extractingPath("$.openMoves.length()").isEqualTo(0);
			assertThat(json).extractingPath("$.years").asArray().contains(LocalDate.now(java.time.ZoneOffset.UTC).getYear(), 2024);
		});
		assertThat(send(ana, HttpMethod.GET, MINE + "/stats?year=2024", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.profitCents").isEqualTo(-3000);
			assertThat(json).extractingPath("$.months[4].incomeCents").isEqualTo(2000);
			assertThat(json).extractingPath("$.months[2].spentCents").isEqualTo(5000);
		});
		assertThat(send(ana, HttpMethod.GET, MINE + "/stats?hobby=gaming", null)).bodyJson()
			.extractingPath("$.profitCents")
			.isEqualTo(467);
		assertThat(send(ana, HttpMethod.GET, MINE + "/lots?sold=false", null)).bodyJson()
			.extractingPath("$.content[*].title")
			.asArray()
			.containsExactly("Caja de sobres");
		assertThat(send(ana, HttpMethod.GET, MINE + "/lots?q=CARTA&year=2024", null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(1);

		// Corregir, deshacer la venta y borrar; lo de otra persona no se toca
		assertThat(send(bob, HttpMethod.PUT, MINE + "/lots/" + id, "{\"title\":\"Mía\"}")).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(bob, HttpMethod.DELETE, MINE + "/lots/" + id, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, HttpMethod.PUT, MINE + "/lots/" + id, "{\"title\":\"Sobres\",\"quantity\":2,\"buyCents\":600}"))
			.bodyJson()
			.extractingPath("$.title")
			.isEqualTo("Sobres");
		send(ana, HttpMethod.POST, MINE + "/lots/" + id + "/sell", "{\"sellCents\":900}");
		assertThat(send(ana, HttpMethod.POST, MINE + "/lots/" + id + "/sell", "{\"sellCents\":900}"))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(send(ana, HttpMethod.POST, MINE + "/lots/" + id + "/reopen", null)).bodyJson()
			.extractingPath("$.soldOn")
			.isNull();
		assertThat(send(ana, HttpMethod.DELETE, MINE + "/lots/" + id, null)).hasStatus(HttpStatus.NO_CONTENT);
	}

	/** Lo pagado y lo que vale, día a día: hoy, lo mismo que dicen los totales (ADR-380). */
	@Test
	void whatWasPaidAgainstWhatItIsWorth() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);
		String up = pricedCard(1500);
		String sold = pricedCard(300);
		jdbc.sql("INSERT INTO item_price_days (item_id, day, currency, price_cents) VALUES "
				+ "(CAST(:up AS uuid), :a, 'EUR', 1000), (CAST(:up AS uuid), :b, 'EUR', 1200), (CAST(:sold AS uuid), :a, 'EUR', 500)")
			.param("up", up)
			.param("sold", sold)
			.param("a", today.minusDays(10))
			.param("b", today.minusDays(4))
			.update();
		assertThat(send(ana, HttpMethod.GET, MINE + "/worth", null)).bodyJson().extractingPath("$.length()").isEqualTo(0);
		add(ana, MINE, "{\"title\":\"Sube\",\"itemId\":\"" + up + "\",\"quantity\":2,\"buyCents\":1600,\"boughtOn\":\""
				+ today.minusDays(30) + "\"}");
		add(ana, MINE, "{\"title\":\"Vendida\",\"itemId\":\"" + sold + "\",\"buyCents\":400,\"boughtOn\":\"" + today.minusDays(8)
				+ "\",\"sellCents\":450,\"soldOn\":\"" + today.minusDays(2) + "\"}");
		add(ana, MINE, "{\"title\":\"Sin precio\",\"buyCents\":9999}");

		assertThat(send(ana, HttpMethod.GET, MINE + "/worth", null)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[*].day").asArray().hasSize(5).startsWith(today.minusDays(10).toString())
				.endsWith(today.toString());
			assertThat(json).extractingPath("$[*].paidCents").isEqualTo(List.of(1600, 2000, 2000, 1600, 1600));
			assertThat(json).extractingPath("$[*].valueCents").isEqualTo(List.of(2000, 2500, 2900, 2400, 3000));
		});
		assertThat(send(ana, HttpMethod.GET, MINE + "/stats", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.openValueCents").isEqualTo(3000);
			assertThat(json).extractingPath("$.openValuedCostCents").isEqualTo(1600);
			assertThat(json).extractingPath("$.openMoves[*].itemId").isEqualTo(List.of(up));
			assertThat(json).extractingPath("$.openMoves[0].valueCents").isEqualTo(3000);
		});
	}

	private String pricedCard(int cents) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, attributes, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, jsonb_build_object('game', 'MAGIC', 'marketPrice',
				  jsonb_build_object('amount', CAST(:cents AS integer), 'currency', 'EUR')), 'ADMIN', 'PUBLISHED'
				FROM content_types t WHERE t.id = CAST('01900000-0000-7000-8000-000000000902' AS uuid)
				""").param("id", id).param("title", "Carta " + id).param("slug", "c-" + id).param("cents", cents).update();
		return id.toString();
	}

	@Test
	void worksWithTheCollection() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String today = LocalDate.now(java.time.ZoneOffset.UTC).toString();
		String item = item();

		// Al ponerlo en la colección sin fecha, se apunta la de hoy
		assertThat(send(ana, HttpMethod.PATCH, "/api/v1/me/items/" + item,
				"{\"inCollection\":true,\"quantity\":2,\"purchasePriceCents\":1500,\"currency\":\"EUR\"}"))
			.bodyJson()
			.extractingPath("$.acquiredAt")
			.isEqualTo(today);
		assertThat(send(ana, HttpMethod.GET, "/api/v1/me/items/ids", null)).bodyJson()
			.extractingPath("$.quantities['" + item + "']")
			.isEqualTo(2);

		// Lo que no tiene precio de compra, solo si se pide y con lo que vale hoy (ADR-323)
		assertThat(send(ana, HttpMethod.GET, MINE + "/from-collection", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.paid").isEqualTo(1);
			assertThat(json).extractingPath("$.estimated").isEqualTo(0);
		});
		// Se trae una sola vez
		assertThat(send(ana, HttpMethod.POST, MINE + "/from-collection", null)).bodyJson().extractingPath("$.added").isEqualTo(1);
		assertThat(send(ana, HttpMethod.POST, MINE + "/from-collection", null)).bodyJson().extractingPath("$.added").isEqualTo(0);
		String lots = AuthTestSupport.contentOf(send(ana, HttpMethod.GET, MINE + "/lots", null).getResponse());
		assertThat((Integer) JsonPath.read(lots, "$.content[0].buyCents")).isEqualTo(3000);

		// Vender uno lo quita también de la colección, si se pide
		send(ana, HttpMethod.POST, MINE + "/lots/" + JsonPath.read(lots, "$.content[0].id") + "/sell",
				"{\"quantity\":1,\"sellCents\":2500,\"updateCollection\":true}");
		assertThat(send(ana, HttpMethod.GET, "/api/v1/me/items/" + item, null)).bodyJson()
			.extractingPath("$.quantity")
			.isEqualTo(1);

		// Y lo comprado entra en ella
		String other = item();
		add(ana, MINE, "{\"itemId\":\"" + other + "\",\"quantity\":2,\"buyCents\":4000,\"updateCollection\":true}");
		assertThat(send(ana, HttpMethod.GET, "/api/v1/me/items/" + other, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.inCollection").isEqualTo(true);
			assertThat(json).extractingPath("$.purchasePriceCents").isEqualTo(2000);
		});
	}

	/** Vender en el modo feria lo que se lleva de la colección (ADR-232). */
	@Test
	void sellsWhatIsTakenToTheFair() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String one = item();
		String two = item();
		send(ana, HttpMethod.PATCH, "/api/v1/me/items/" + one,
				"{\"inCollection\":true,\"quantity\":2,\"purchasePriceCents\":1500,\"currency\":\"EUR\"}");
		send(ana, HttpMethod.PATCH, "/api/v1/me/items/" + two, "{\"inCollection\":true}");
		assertThat(send(ana, HttpMethod.POST, "/api/v1/me/items/bulk",
				"{\"itemIds\":[\"" + two + "\"],\"action\":\"FOR_SALE\",\"forSale\":true}"))
			.bodyJson()
			.extractingPath("$.done")
			.isEqualTo(1);
		assertThat(send(ana, HttpMethod.GET, "/api/v1/me/items?inCollection=true&sort=sale", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.content[0].itemId").isEqualTo(two);
				assertThat(json).extractingPath("$.content[0].forSale").isEqualTo(true);
				assertThat(json).extractingPath("$.totalElements").isEqualTo(2);
			});
		assertThat(send(ana, HttpMethod.GET, "/api/v1/me/items?forSale=true", null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(1);

		// Más de las que hay: no se vende nada, tampoco lo demás
		String sale = "{\"currency\":\"EUR\",\"lines\":[{\"itemId\":\"" + two + "\",\"sellCents\":700},{\"itemId\":\"" + one
				+ "\",\"quantity\":%d,\"sellCents\":2000}]}";
		assertThat(send(ana, HttpMethod.POST, MINE + "/sales", sale.formatted(3))).hasStatus(422);
		assertThat(send(ana, HttpMethod.GET, MINE + "/lots", null)).bodyJson().extractingPath("$.totalElements").isEqualTo(0);

		assertThat(send(ana, HttpMethod.POST, MINE + "/sales", sale.formatted(1))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, HttpMethod.GET, MINE + "/stats", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.incomeCents").isEqualTo(2700);
			assertThat(json).extractingPath("$.soldUnits").isEqualTo(2);
			assertThat(json).extractingPath("$.profitCents").isEqualTo(500);
			assertThat(json).extractingPath("$.unknownCost").isEqualTo(1);
		});
		assertThat(send(ana, HttpMethod.GET, "/api/v1/me/items/" + one, null)).bodyJson().extractingPath("$.quantity").isEqualTo(1);
		assertThat(send(ana, HttpMethod.GET, "/api/v1/me/items/" + two, null)).bodyJson()
			.extractingPath("$.inCollection")
			.isEqualTo(false);
		assertThat(send(ana, HttpMethod.POST, MINE + "/sales", sale.formatted(1))).hasStatus(422);
	}

	@Test
	void shopsKeepTheirOwnAndSalesAreWrittenDown() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn buyer = auth.registerVerifyAndLogin();
		String shop = JsonPath.read(AuthTestSupport.contentOf(
				send(owner, HttpMethod.POST, "/api/v1/shops", "{\"name\":\"Cuentas " + System.nanoTime() + "\"}").getResponse()),
				"$.id");
		String base = "/api/v1/shops/" + shop + "/ledger";
		String item = item();
		assertThat(send(buyer, HttpMethod.GET, base + "/stats", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(buyer, HttpMethod.POST, base + "/lots", "{\"title\":\"x\"}")).hasStatus(HttpStatus.NOT_FOUND);

		// Compra tres a un proveedor y pone dos a la venta, que se reservan y se venden
		add(owner, base, "{\"itemId\":\"" + item + "\",\"quantity\":3,\"buyCents\":3000}");
		String product = JsonPath.read(AuthTestSupport.contentOf(send(owner, HttpMethod.POST, "/api/v1/shops/" + shop + "/products",
				"{\"itemId\":\"" + item + "\",\"priceCents\":2500,\"stock\":3}").getResponse()), "$.id");
		String reservation = JsonPath.read(AuthTestSupport.contentOf(send(buyer, HttpMethod.POST,
				"/api/v1/shops/" + shop + "/products/" + product + "/reservations", "{\"quantity\":2}").getResponse()), "$.id");
		send(owner, HttpMethod.POST, "/api/v1/reservations/" + reservation + "/confirm", null);
		assertThat(send(owner, HttpMethod.POST, "/api/v1/reservations/" + reservation + "/complete", "{\"amountCents\":5500}"))
			.hasStatusOk();

		assertThat(send(owner, HttpMethod.GET, base + "/stats", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.profitCents").isEqualTo(3500);
			assertThat(json).extractingPath("$.openUnits").isEqualTo(1);
			assertThat(json).extractingPath("$.openCents").isEqualTo(1000);
		});
		assertThat(send(buyer, HttpMethod.GET, MINE + "/lots", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.content[0].buyCents").isEqualTo(5500);
			assertThat(json).extractingPath("$.content[0].automatic").isEqualTo(true);
			assertThat(json).extractingPath("$.content[0].hobby").isNotNull();
		});
		// Lo de la tienda no sale en lo personal de quien la lleva
		assertThat(send(owner, HttpMethod.GET, MINE + "/lots", null)).bodyJson().extractingPath("$.totalElements").isEqualTo(0);
	}

	/** Anime, manga, manhwa… por separado (ADR-195). */
	@Test
	void animeAndMangaAreSections() {
		for (String[] row : List.of(new String[] { "ANIME", "ANIME" }, new String[] { "MANGA", "MANGA" },
				new String[] { "MANGA", "MANHWA" })) {
			UUID id = UUID.randomUUID();
			jdbc.sql("""
					INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes)
					SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED', jsonb_build_object('origin', CAST(:o AS text))
					FROM content_types t JOIN hobbies h ON h.id = t.hobby_id WHERE h.slug = 'anime-manga' AND t.code = :type
					""").param("id", id).param("title", "Sección " + id).param("slug", "s-" + id).param("o", row[1])
				.param("type", row[0]).update();
		}
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(send(ana, HttpMethod.GET, "/api/v1/me/navigation", null)).bodyJson()
			.extractingPath("$.hobbies[?(@.slug=='anime-manga')].sections[*].code")
			.asArray()
			.contains("ANIME", "MANGA", "MANHWA");
		assertThat(send(ana, HttpMethod.GET, "/api/v1/items?hobby=anime-manga&type=MANGA&attr=origin:MANHWA&size=50", null)).bodyJson()
			.extractingPath("$.content[*].contentType")
			.asArray()
			.isNotEmpty()
			.containsOnly("MANGA");
	}

	/** Un item creado sin decir de qué sección es no puede quedarse fuera de todas. */
	@Test
	void anAnimeWithoutSectionGetsItsOwn() {
		LoggedIn admin = new AuthTestSupport(mvc, mail).admin(jdbc);
		for (String type : List.of("ANIME", "MANGA")) {
			assertThat(send(admin, HttpMethod.POST, "/api/v1/admin/items", """
					{"hobby":"anime-manga","type":"%s","title":"Sin sección %s"}
					""".formatted(type, UUID.randomUUID()))).bodyJson().extractingPath("$.attributes.origin").isEqualTo(type);
		}
	}

	private String add(LoggedIn who, String base, String json) {
		MvcTestResult result = send(who, HttpMethod.POST, base + "/lots", json);
		assertThat(result).hasStatus(HttpStatus.CREATED);
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private String item() {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST(:type AS uuid)
				""").param("id", id).param("title", "Apunte " + id).param("slug", "l-" + id).param("type", GAME_TYPE).update();
		return id.toString();
	}

	private MvcTestResult send(LoggedIn who, HttpMethod method, String uri, String json) {
		var request = mvc.method(method).uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
