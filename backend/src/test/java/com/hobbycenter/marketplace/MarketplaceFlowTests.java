package com.hobbycenter.marketplace;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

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
 * Fase 15: anuncio desde la colección, búsqueda, oferta, contraoferta, transacción
 * (envío, recepción, cancelación), mensajes, valoraciones, avisos, reporte y RGPD.
 */
@IntegrationTest
class MarketplaceFlowTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	List<com.hobbycenter.files.FileReferences> fileReferences;

	@Test
	void listOfferNegotiateTradeAndRate() throws InterruptedException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String suffix = Long.toString(System.nanoTime(), 36);
		UUID chrono = gameItem("Chrono" + suffix + " Quest");
		UUID tetra = gameItem("Tetra Blocks " + suffix);
		UUID bobsGame = gameItem("Bob Racing " + suffix);

		// Solo se anuncia lo que se tiene en la colección
		String sale = "{\"itemId\":\"%s\",\"type\":\"SALE\",\"priceCents\":2500,\"condition\":\"GOOD\",\"location\":\"Madrid\"}"
			.formatted(chrono);
		assertThat(send(ana, "POST", "/api/v1/marketplace/listings", sale)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + chrono, "{\"inCollection\":true}")).hasStatusOk();
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + tetra, "{\"inCollection\":true}")).hasStatusOk();
		assertThat(send(bob, "PUT", "/api/v1/me/items/" + bobsGame, "{\"inCollection\":true}")).hasStatusOk();
		assertThat(send(ana, "POST", "/api/v1/marketplace/listings",
				"{\"itemId\":\"%s\",\"type\":\"SALE\"}".formatted(chrono))).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "POST", "/api/v1/marketplace/listings",
				"{\"itemId\":\"%s\",\"type\":\"SALE\",\"priceCents\":100,\"photoFileIds\":[\"%s\"]}".formatted(chrono,
						UUID.randomUUID()))).hasStatus(HttpStatus.BAD_REQUEST);
		MvcTestResult created = send(ana, "POST", "/api/v1/marketplace/listings", sale);
		assertThat(created).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.status").isEqualTo("ACTIVE");
			assertThat(json).extractingPath("$.shipping").asArray().containsExactly("IN_PERSON", "SHIPPING");
			assertThat(json).extractingPath("$.mine").isEqualTo(true);
		});
		String listing = JsonPath.read(body(created), "$.id");
		assertThat(send(ana, "POST", "/api/v1/marketplace/listings", sale)).hasStatus(HttpStatus.CONFLICT);

		// Búsqueda pública por hobby, título y tipo
		assertThat(send(null, "GET", "/api/v1/marketplace/listings?hobby=gaming&q=chrono" + suffix, null))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.totalElements").isEqualTo(1);
				assertThat(json).extractingPath("$.content[0].seller.username").isEqualTo(ana.username());
				assertThat(json).extractingPath("$.content[0].priceCents").isEqualTo(2500);
			});
		assertThat(send(null, "GET", "/api/v1/marketplace/listings?type=TRADE&q=" + suffix, null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);

		// Filtros de precio, condición, ubicación (sin acentos ni mayúsculas), entrega y orden
		String byTitle = "/api/v1/marketplace/listings?q=chrono" + suffix;
		assertThat(send(null, "GET", byTitle + "&minPrice=3000", null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);
		assertThat(send(null, "GET",
				byTitle + "&minPrice=2000&maxPrice=3000&condition=GOOD&location=MADR&shipping=SHIPPING&sort=PRICE_ASC", null))
			.bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(1);
		assertThat(send(null, "GET", byTitle + "&condition=MINT", null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);
		assertThat(send(null, "GET", byTitle + "&location=barcelona", null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);
		assertThat(send(null, "GET", byTitle + "&sort=CHEAPEST", null)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(null, "GET", byTitle + "&minPrice=5&maxPrice=1", null)).hasStatus(HttpStatus.BAD_REQUEST);

		// Oferta, contraoferta y aceptación
		assertThat(send(ana, "POST", "/api/v1/marketplace/listings/" + listing + "/offers", "{\"amountCents\":2000}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		MvcTestResult offered = send(bob, "POST", "/api/v1/marketplace/listings/" + listing + "/offers",
				"{\"amountCents\":2000,\"message\":\"¿Me lo dejas en 20?\"}");
		assertThat(offered).hasStatus(HttpStatus.CREATED);
		String offer = JsonPath.read(body(offered), "$.id");
		assertThat(send(bob, "POST", "/api/v1/marketplace/listings/" + listing + "/offers", "{\"amountCents\":2100}"))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(send(bob, "GET", "/api/v1/marketplace/listings/" + listing, null)).bodyJson()
			.extractingPath("$.canOffer")
			.isEqualTo(false);
		await(ana, "/api/v1/me/notifications",
				b -> JsonPath.<List<String>>read(b, "$.content[*].type").contains("MARKETPLACE_OFFER"));
		assertThat(send(ana, "GET", "/api/v1/marketplace/listings/" + listing, null)).bodyJson()
			.extractingPath("$.pendingOffers")
			.isEqualTo(1);
		assertThat(send(bob, "POST", "/api/v1/marketplace/offers/" + offer + "/accept", null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		MvcTestResult countered = send(ana, "POST", "/api/v1/marketplace/offers/" + offer + "/counter", "{\"amountCents\":2300}");
		assertThat(countered).hasStatus(HttpStatus.CREATED);
		String counter = JsonPath.read(body(countered), "$.id");
		assertThat(send(ana, "POST", "/api/v1/marketplace/offers/" + counter + "/accept", null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(bob, "GET", "/api/v1/marketplace/listings/" + listing + "/offers", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$[*].status").asArray().containsExactly("PENDING", "COUNTERED");
				assertThat(json).extractingPath("$[0].canRespond").isEqualTo(true);
			});
		String tx = JsonPath.read(body(send(bob, "POST", "/api/v1/marketplace/offers/" + counter + "/accept", null)),
				"$.transactionId");
		assertThat(send(null, "GET", "/api/v1/marketplace/listings/" + listing, null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("RESERVED");

		// Transacción: el vendedor envía, hablan, el comprador confirma y se valoran
		String txUri = "/api/v1/marketplace/transactions/" + tx;
		assertThat(send(bob, "GET", txUri, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.status").isEqualTo("AGREED");
			assertThat(json).extractingPath("$.amountCents").isEqualTo(2300);
			assertThat(json).extractingPath("$.role").isEqualTo("BUYER");
			assertThat(json).extractingPath("$.canShip").isEqualTo(false);
		});
		LoggedIn carol = auth.registerVerifyAndLogin();
		assertThat(send(carol, "GET", txUri, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(bob, "POST", txUri + "/ship", null)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "POST", txUri + "/ship", null)).bodyJson().extractingPath("$.status").isEqualTo("SHIPPED");
		// Con qué lo manda (ADR-331): lo escribe quien envía y lo ven los dos
		UUID photo = packagePhoto(ana);
		assertThat(send(bob, "PUT", txUri + "/shipment", "{\"tracking\":\"PQ123\"}")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "PUT", txUri + "/shipment", "{\"tracking\":\"<b>\"}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "PUT", txUri + "/shipment", "{\"photoFileIds\":[\"%s\"]}".formatted(packagePhoto(bob))))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "PUT", txUri + "/shipment",
				"{\"carrier\":\" Correos \",\"tracking\":\"PQ4F6E0123456780\",\"photoFileIds\":[\"%s\"]}".formatted(photo))).hasStatusOk();
		assertThat(send(bob, "GET", txUri, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.canEditShipment").isEqualTo(false);
			assertThat(json).extractingPath("$.shipments[0].role").isEqualTo("SELLER");
			assertThat(json).extractingPath("$.shipments[0].carrier").isEqualTo("Correos");
			assertThat(json).extractingPath("$.shipments[0].tracking").isEqualTo("PQ4F6E0123456780");
			assertThat(json).extractingPath("$.shipments[0].photos[0].id").isEqualTo(photo.toString());
		});
		assertThat(send(admin, "GET", txUri, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(fileReferences).anySatisfy(r -> assertThat(r.inUse(List.of(photo))).containsExactly(photo));
		await(bob, "/api/v1/me/notifications", b -> JsonPath.<List<String>>read(b, "$.content[*].payload.status").contains("TRACKING"));
		assertThat(send(bob, "POST", txUri + "/messages", "{\"body\":\"¡Recibido mañana!\"}")).hasStatus(HttpStatus.CREATED);
		assertThat(send(ana, "GET", txUri + "/messages", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].body").isEqualTo("¡Recibido mañana!");
			assertThat(json).extractingPath("$[0].mine").isEqualTo(false);
		});
		assertThat(send(ana, "POST", txUri + "/feedback", "{\"rating\":5}")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(bob, "POST", txUri + "/collection", null)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(bob, "POST", txUri + "/complete", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.canReview").isEqualTo(true);
			assertThat(json).extractingPath("$.canUpdateCollection").isEqualTo(true);
			assertThat(json).extractingPath("$.quantity").isEqualTo(1);
		});

		// Traspaso a la colección, una vez por parte: el comprador lo suma con su precio, el vendedor lo resta
		assertThat(send(bob, "POST", txUri + "/collection", null)).bodyJson()
			.extractingPath("$.canUpdateCollection")
			.isEqualTo(false);
		assertThat(send(bob, "POST", txUri + "/collection", null)).hasStatus(HttpStatus.CONFLICT);
		assertThat(send(bob, "GET", "/api/v1/me/items/" + chrono, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.inCollection").isEqualTo(true);
			assertThat(json).extractingPath("$.purchasePriceCents").isEqualTo(2300);
		});
		assertThat(send(ana, "POST", txUri + "/collection", null)).hasStatusOk();
		assertThat(send(ana, "GET", "/api/v1/me/items/" + chrono, null)).bodyJson()
			.extractingPath("$.inCollection")
			.isEqualTo(false);
		assertThat(send(bob, "POST", txUri + "/feedback", "{\"rating\":5,\"comment\":\"Todo perfecto\"}"))
			.hasStatus(HttpStatus.CREATED);
		assertThat(send(bob, "POST", txUri + "/feedback", "{\"rating\":4}")).hasStatus(HttpStatus.CONFLICT);
		assertThat(send(ana, "POST", txUri + "/feedback", "{\"rating\":4}")).hasStatus(HttpStatus.CREATED);
		assertThat(send(null, "GET", "/api/v1/users/" + ana.username() + "/feedback", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.user.rating").isEqualTo(5.0);
			assertThat(json).extractingPath("$.user.ratingCount").isEqualTo(1);
			assertThat(json).extractingPath("$.sales").isEqualTo(1);
			assertThat(json).extractingPath("$.content[0].comment").isEqualTo("Todo perfecto");
			assertThat(json).extractingPath("$.content[0].role").isEqualTo("BUYER");
		});
		assertThat(send(ana, "GET", "/api/v1/marketplace/listings/" + listing, null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("SOLD");
		await(ana, "/api/v1/me/notifications", b -> JsonPath.<List<String>>read(b, "$.content[*].type")
			.containsAll(List.of("MARKETPLACE_OFFER_ACCEPTED", "MARKETPLACE_TRANSACTION", "MARKETPLACE_MESSAGE")));

		// Intercambio: hay que ofrecer items propios; cancelar el acuerdo reactiva el anuncio
		String trade = JsonPath.read(body(send(ana, "POST", "/api/v1/marketplace/listings",
				"{\"itemId\":\"%s\",\"type\":\"TRADE\",\"shipping\":[\"IN_PERSON\"]}".formatted(tetra))), "$.id");
		assertThat(send(bob, "POST", "/api/v1/marketplace/listings/" + trade + "/offers", "{\"amountCents\":500}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(bob, "POST", "/api/v1/marketplace/listings/" + trade + "/offers",
				"{\"offeredItemIds\":[\"%s\"]}".formatted(tetra))).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		String tradeOffer = JsonPath.read(body(send(bob, "POST", "/api/v1/marketplace/listings/" + trade + "/offers",
				"{\"offeredItemIds\":[\"%s\"]}".formatted(bobsGame))), "$.id");
		String tradeTx = JsonPath.read(body(send(ana, "POST", "/api/v1/marketplace/offers/" + tradeOffer + "/accept", null)),
				"$.transactionId");
		assertThat(send(ana, "GET", "/api/v1/marketplace/transactions/" + tradeTx, null)).bodyJson()
			.extractingPath("$.offeredItems[0].title")
			.isEqualTo("Bob Racing " + suffix);
		assertThat(send(ana, "DELETE", "/api/v1/marketplace/listings/" + trade, null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(bob, "POST", "/api/v1/marketplace/transactions/" + tradeTx + "/cancel", null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("CANCELLED");
		assertThat(send(null, "GET", "/api/v1/marketplace/listings/" + trade, null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("ACTIVE");

		// Reporte del anuncio y retirada por moderación
		String report = JsonPath.read(body(send(bob, "POST", "/api/v1/reports",
				"{\"targetType\":\"LISTING\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(trade))), "$.id");
		assertThat(send(admin, "GET", "/api/v1/admin/reports?status=OPEN&size=100", null)).bodyJson()
			.extractingPath("$.content[?(@.id == '" + report + "')].targetPath")
			.asArray()
			.containsExactly("/marketplace/" + trade);
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + report + "/resolve", "{\"removeContent\":true}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "GET", "/api/v1/marketplace/listings/" + trade, null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("CANCELLED");
		assertThat(send(null, "GET", "/api/v1/marketplace/listings/" + trade, null)).hasStatus(HttpStatus.NOT_FOUND);

		// Exportación RGPD
		assertThat(send(ana, "POST", "/api/v1/me/export", null)).bodyJson()
			.extractingPath("$.marketplace.transactions.length()")
			.isEqualTo(2);
	}

	/** ADR-193: se oferta por unas cuantas unidades; el anuncio sigue con las que quedan. */
	@Test
	void anOfferTakesOnlyTheUnitsItAsksFor() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn carol = auth.registerVerifyAndLogin();
		UUID item = gameItem("Repetido " + UUID.randomUUID());
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + item, "{\"inCollection\":true,\"quantity\":3}")).hasStatusOk();
		String listing = JsonPath.read(body(send(ana, "POST", "/api/v1/marketplace/listings",
				"{\"itemId\":\"%s\",\"type\":\"SALE\",\"priceCents\":500,\"quantity\":3}".formatted(item))), "$.id");
		String offers = "/api/v1/marketplace/listings/" + listing + "/offers";

		String two = JsonPath.read(body(send(bob, "POST", offers, "{\"amountCents\":900,\"quantity\":2}")), "$.id");
		assertThat(send(carol, "POST", offers, "{\"amountCents\":2000,\"quantity\":4}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "POST", "/api/v1/marketplace/offers/" + two + "/accept", null)).hasStatusOk();
		assertThat(send(carol, "GET", "/api/v1/marketplace/listings/" + listing, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.status").isEqualTo("ACTIVE");
			assertThat(json).extractingPath("$.quantity").isEqualTo(1);
		});
		assertThat(send(carol, "POST", offers, "{\"amountCents\":900,\"quantity\":2}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		String last = JsonPath.read(body(send(carol, "POST", offers, "{\"amountCents\":500,\"quantity\":1}")), "$.id");
		assertThat(send(ana, "POST", "/api/v1/marketplace/offers/" + last + "/accept", null)).hasStatusOk();
		assertThat(send(bob, "GET", "/api/v1/marketplace/listings/" + listing, null)).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("RESERVED");
	}

	/** ADR-338: varios anuncios de una vez; el que no se puede no impide los demás. */
	@Test
	void severalListingsAtOnce() {
		LoggedIn seller = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID mine = gameItem("Lote uno " + UUID.randomUUID());
		UUID other = gameItem("Lote dos " + UUID.randomUUID());
		UUID notMine = gameItem("Lote ajeno " + UUID.randomUUID());
		for (UUID item : List.of(mine, other)) {
			assertThat(send(seller, "PUT", "/api/v1/me/items/" + item, "{\"inCollection\":true}")).hasStatusOk();
		}
		String line = "{\"itemId\":\"%s\",\"type\":\"SALE\",\"priceCents\":%d}";
		String all = "{\"listings\":[" + String.join(",", line.formatted(mine, 800), line.formatted(notMine, 500),
				line.formatted(other, 1200)) + "]}";
		assertThat(send(seller, "POST", "/api/v1/marketplace/listings/batch", all)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.created").asArray().containsExactly(mine.toString(), other.toString());
			assertThat(json).extractingPath("$.failures[0].itemId").isEqualTo(notMine.toString());
			assertThat(json).extractingPath("$.failures[0].error").isEqualTo("not-in-collection");
		});
		assertThat(send(seller, "POST", "/api/v1/marketplace/listings/batch", all)).bodyJson()
			.extractingPath("$.failures[0].error")
			.isEqualTo("listing-exists");
		assertThat(send(seller, "POST", "/api/v1/marketplace/listings/batch", "{\"listings\":[]}")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	private UUID packagePhoto(LoggedIn owner) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO files (id, owner_id, bucket, object_key, content_type, size_bytes, checksum_sha256, purpose, visibility)
				SELECT :id, u.id, 'test', 'package-photo/' || :id, 'image/png', 1, repeat('0', 64), 'PACKAGE_PHOTO', 'PUBLIC'
				FROM users u WHERE u.email = :e
				""").param("id", id).param("e", owner.email()).update();
		return id;
	}

	private UUID gameItem(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				VALUES (:id, '01900000-0000-7000-8000-000000000701', '01900000-0000-7000-8000-000000000702', 1,
				        :title, :slug, 'ADMIN', 'PUBLISHED')
				""").param("id", id).param("title", title).param("slug", "m-" + id).update();
		return id;
	}

	private String await(LoggedIn who, String uri, Predicate<String> condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (true) {
			String b = body(send(who, "GET", uri, null));
			if (condition.test(b)) {
				return b;
			}
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met for " + uri + ": " + b);
			}
			Thread.sleep(150);
		}
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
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
		request.header(HttpHeaders.ACCEPT_LANGUAGE, "es");
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
