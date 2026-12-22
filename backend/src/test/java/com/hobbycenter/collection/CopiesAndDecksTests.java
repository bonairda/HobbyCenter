package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.files.FileReferences;
import com.jayway.jsonpath.JsonPath;

/** Ficha de cada copia, ubicaciones y mazos (ADR-248 a ADR-250). */
@IntegrationTest
class CopiesAndDecksTests {

	static final String CARD = "01900000-0000-7000-8000-000000000902";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	List<FileReferences> references;

	private final String tag = UUID.randomUUID().toString().substring(0, 8);

	@Test
	void aGradedCopyHasItsRecordItsPhotosAndItsValue() throws Exception {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		LoggedIn eva = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID card = card("POKEMON", "Graduada", "1", 1000);
		String copies = "/me/items/" + card + "/copies";
		assertThat(send(ana, "POST", copies, "{}")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		send(ana, "PUT", "/me/items/" + card, "{\"inCollection\":true,\"quantity\":2}");

		String photo = photo(ana);
		String body = "{\"company\":\"psa\",\"grade\":9.5,\"certificate\":\" 123 \",\"valueCents\":50000,\"location\":\"Caja fuerte\",\"photoFileIds\":[\"%s\"]}";
		assertThat(send(eva, "POST", copies, body.formatted(photo))).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		String made = text(send(ana, "POST", copies, body.formatted(photo)));
		assertThat(JsonPath.<String>read(made, "$.company")).isEqualTo("PSA");
		assertThat(JsonPath.<Double>read(made, "$.grade")).isEqualTo(9.5);
		assertThat(JsonPath.<String>read(made, "$.certificate")).isEqualTo("123");
		assertThat(JsonPath.<String>read(made, "$.currency")).isEqualTo("EUR");
		assertThat(JsonPath.<List<String>>read(made, "$.photos[*].id")).containsExactly(photo);
		assertThat(references.stream().flatMap(r -> r.inUse(List.of(UUID.fromString(photo))).stream()))
			.containsExactly(UUID.fromString(photo));

		// Una vale lo suyo; la otra, el precio de mercado
		assertThat(JsonPath.<Integer>read(text(send(ana, "GET", "/me/items/value?hobby=tcg", null)), "$.valueCents"))
			.isEqualTo(51_000);

		// No hay más fichas que copias, y nadie más las ve ni las toca
		assertThat(send(ana, "POST", copies, "{\"notes\":\"La otra\"}")).hasStatus(HttpStatus.CREATED);
		assertThat(send(ana, "POST", copies, "{}")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		String id = JsonPath.read(made, "$.id");
		assertThat(send(eva, "GET", copies, null)).bodyJson().extractingPath("$").asArray().isEmpty();
		assertThat(send(eva, "PUT", copies + "/" + id, "{}")).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(eva, "DELETE", copies + "/" + id, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, "PUT", copies + "/" + id, "{\"company\":\"PSA\",\"grade\":11}")).hasStatus(HttpStatus.BAD_REQUEST);
		// Sin empresa no hay nota
		assertThat(send(ana, "PUT", copies + "/" + id, "{\"grade\":9}")).bodyJson().extractingPath("$.grade").isNull();
		assertThat(send(ana, "DELETE", copies + "/" + id, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "GET", copies, null)).bodyJson().extractingPath("$").asArray().hasSize(1);
	}

	@Test
	void theCollectionIsFilteredByWhereItIsKept() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID a = card("POKEMON", "En caja", "1", 10);
		UUID b = card("POKEMON", "En carpeta", "2", 10);
		UUID c = card("POKEMON", "Suelta", "3", 10);
		assertThat(send(ana, "PUT", "/me/items/" + a, "{\"inCollection\":true,\"location\":\"  Caja   1 \"}")).bodyJson()
			.extractingPath("$.location").isEqualTo("Caja 1");
		// Guardar otra cosa no la mueve
		assertThat(send(ana, "PUT", "/me/items/" + a, "{\"inCollection\":true,\"quantity\":2}")).bodyJson()
			.extractingPath("$.location").isEqualTo("Caja 1");
		send(ana, "PUT", "/me/items/" + b, "{\"inCollection\":true}");
		send(ana, "PUT", "/me/items/" + c, "{\"inCollection\":true}");
		assertThat(send(ana, "POST", "/me/items/bulk",
				"{\"itemIds\":[\"%s\"],\"action\":\"LOCATION\",\"location\":\"Carpeta\"}".formatted(b))).bodyJson()
			.extractingPath("$.done").isEqualTo(1);
		assertThat(ids(ana, "Caja 1")).containsExactly(a.toString());
		assertThat(ids(ana, "NONE")).containsExactly(c.toString());
		assertThat(send(ana, "PUT", "/me/items/locations", "{\"from\":\"Caja 1\",\"to\":\"Carpeta\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(ids(ana, "Carpeta")).containsExactlyInAnyOrder(a.toString(), b.toString());
		assertThat(send(ana, "GET", "/me/items/stats?hobby=tcg", null)).bodyJson()
			.extractingPath("$.byLocation.Carpeta").isEqualTo(2);
	}

	@Test
	void aDeckKnowsWhatIsMissingAndWhatItCosts() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		LoggedIn eva = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String code = "QX" + (int) (Math.random() * 90 + 10) + "-0";
		UUID nami = card("ONE_PIECE", "Nami " + tag, code + "16", 200);
		UUID namiAlt = card("ONE_PIECE", "Nami " + tag + " (Alternate Art)", code + "16_p1", 9000);
		UUID leader = card("ONE_PIECE", "Zoro " + tag, code + "01", 300);
		UUID other = card("POKEMON", "Pikachu " + tag, "7", 100);
		send(ana, "PUT", "/me/items/" + namiAlt, "{\"inCollection\":true}");

		String deck = text(send(ana, "POST", "/me/decks?hobby=tcg", "{\"name\":\" Rojo \",\"section\":\"ONE_PIECE\"}"));
		String id = JsonPath.read(deck, "$.id");
		assertThat(JsonPath.<String>read(deck, "$.name")).isEqualTo("Rojo");
		String list = "Leader\\n1 %s01\\nDeck\\n4 Nami %s16\\n2 Esta no existe\\n".formatted(code, code);
		assertThat(send(ana, "POST", "/me/decks/" + id + "/import", "{\"text\":\"" + list + "\"}")).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.added").isEqualTo(5);
			assertThat(json).extractingPath("$.unknown").asArray().containsExactly("2 Esta no existe");
		});
		deck = text(send(ana, "GET", "/me/decks/" + id, null));
		assertThat(JsonPath.<List<String>>read(deck, "$.cards[?(@.zone=='EXTRA')].item.id")).containsExactly(leader.toString());
		// La ilustración especial que tiene cuenta como una de las cuatro
		assertThat(JsonPath.<List<Integer>>read(deck, "$.cards[?(@.zone=='MAIN')].owned")).containsExactly(1);
		assertThat(JsonPath.<Integer>read(deck, "$.missing")).isEqualTo(4);
		assertThat(JsonPath.<Integer>read(deck, "$.missingCents")).isEqualTo(3 * 200 + 300);
		assertThat(JsonPath.<List<String>>read(deck, "$.tooMany")).isEmpty();

		// Cinco iguales avisa, pero se guarda; una carta de otro juego, no
		String card = "{\"itemId\":\"%s\",\"zone\":\"MAIN\",\"quantity\":%d}";
		assertThat(send(ana, "PUT", "/me/decks/" + id + "/cards", card.formatted(nami, 5))).bodyJson()
			.extractingPath("$.tooMany").asArray().hasSize(1);
		assertThat(send(ana, "PUT", "/me/decks/" + id + "/cards", card.formatted(other, 1)))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "POST", "/me/decks/" + id + "/wish", null)).bodyJson().extractingPath("$.added").isEqualTo(2);
		assertThat(send(ana, "GET", "/me/items/" + leader, null)).bodyJson().extractingPath("$.inWishlist").isEqualTo(true);
		assertThat(send(ana, "GET", "/me/decks?hobby=tcg&section=ONE_PIECE", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].cards").isEqualTo(6);
			assertThat(json).extractingPath("$[0].missing").isEqualTo(5);
		});
		assertThat(send(ana, "PUT", "/me/decks/" + id + "/cards", card.formatted(nami, 0))).bodyJson()
			.extractingPath("$.cards").asArray().hasSize(1);

		// Solo de quien lo hizo, y solo en los hobbies de cartas
		assertThat(send(eva, "GET", "/me/decks/" + id, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(eva, "DELETE", "/me/decks/" + id, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, "POST", "/me/decks?hobby=gaming", "{\"name\":\"No\"}")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "DELETE", "/me/decks/" + id, null)).hasStatus(HttpStatus.NO_CONTENT);
	}

	private String photo(LoggedIn user) throws Exception {
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB), "png", png);
		return JsonPath.read(text(mvc.post()
			.uri("/api/v1/files?purpose=COPY_PHOTO")
			.multipart()
			.file(new MockMultipartFile("file", "copia.png", "image/png", png.toByteArray()))
			.header("Authorization", user.bearer())
			.exchange()), "$.id");
	}

	private List<String> ids(LoggedIn user, String location) {
		return JsonPath.read(text(send(user, "GET", "/me/items?hobby=tcg&inCollection=true&location=" + location, null)),
				"$.content[*].itemId");
	}

	private static String text(MvcTestResult r) {
		return new String(r.getMvcResult().getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
	}

	private MvcTestResult send(LoggedIn user, String method, String uri, String json) {
		var request = mvc.method(org.springframework.http.HttpMethod.valueOf(method)).uri(java.net.URI.create(
				org.springframework.web.util.UriComponentsBuilder.fromUriString("/api/v1" + uri).build().encode().toString()));
		if (user != null) {
			request = request.header("Authorization", user.bearer());
		}
		return (json == null ? request : request.contentType("application/json").content(json)).exchange();
	}

	private UUID card(String game, String title, String number, int cents) {
		return item(CARD, title, """
				{"game": "%s", "setCode": "Q%s", "set": "Edición %s", "collectorNumber": "%s", "cardmarketId": "777",
				 "marketPrice": {"amount": %d, "currency": "EUR"}}""".formatted(game, tag, tag, number, cents));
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
				""").param("id", id).param("title", title).param("slug", "cd-" + id).param("a", attributes).param("type", type).update();
		return id;
	}

}
