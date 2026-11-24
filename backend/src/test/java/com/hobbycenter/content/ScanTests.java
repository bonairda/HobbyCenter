package com.hobbycenter.content;

import static org.assertj.core.api.Assertions.assertThat;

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

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/** Añadir items escaneando (Fase 17): código de barras, texto reconocido y códigos aprendidos. */
@IntegrationTest
class ScanTests {

	private static final String GAMING = "01900000-0000-7000-8000-000000000701";

	private static final String GAME_TYPE = "01900000-0000-7000-8000-000000000702";

	private static final String BOOKS = "01900000-0000-7000-8000-000000000b01";

	private static final String BOOK_TYPE = "01900000-0000-7000-8000-000000000b02";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void barcodeFindsItemsByAttributeAndEquivalentCodes() {
		String suffix = Long.toString(System.nanoTime(), 36);
		UUID book = item(BOOKS, BOOK_TYPE, "Dune " + suffix, "{\"isbn\": \"9780441013593\"}");

		// ISBN-13 tal cual, ISBN-10 equivalente y con guiones
		assertThat(titles("/api/v1/items/scan/code?hobby=books&code=9780441013593")).contains("Dune " + suffix);
		assertThat(titles("/api/v1/items/scan/code?hobby=books&code=0441013597")).contains("Dune " + suffix);
		assertThat(titles("/api/v1/items/scan/code?hobby=books&code=978-0-441-01359-3")).contains("Dune " + suffix);
		// Otro hobby, código inválido o hobby desconocido
		assertThat(titles("/api/v1/items/scan/code?hobby=gaming&code=9780441013593")).isEmpty();
		assertThat(send(null, "GET", "/api/v1/items/scan/code?hobby=books&code=abc", null)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(null, "GET", "/api/v1/items/scan/code?hobby=nope&code=9780441013593", null))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(book).isNotNull();
	}

	@Test
	void confirmedCodesAreRemembered() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn admin = auth.admin(jdbc);
		String suffix = Long.toString(System.nanoTime(), 36);
		UUID game = item(GAMING, GAME_TYPE, "Escaneado " + suffix, "{}");
		String ean = "84" + String.format("%011d", Math.abs(suffix.hashCode()) % 100_000_000_000L);
		String lookup = "/api/v1/items/scan/code?hobby=gaming&code=" + ean;
		assertThat(titles(lookup)).doesNotContain("Escaneado " + suffix);

		String body = "{\"code\":\"" + ean + "\"}";
		assertThat(send(null, "POST", "/api/v1/items/" + game + "/codes", body)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(send(ana, "POST", "/api/v1/items/" + game + "/codes", "{\"code\":\"12\"}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "POST", "/api/v1/items/" + UUID.randomUUID() + "/codes", body)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, "POST", "/api/v1/items/" + game + "/codes", body)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "POST", "/api/v1/items/" + game + "/codes", body)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(titles(lookup)).containsExactly("Escaneado " + suffix);

		// Moderación de los códigos: solo con content.item.write
		assertThat(send(ana, "GET", "/api/v1/items/" + game + "/codes", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "GET", "/api/v1/items/" + game + "/codes", null)).bodyJson()
			.extractingPath("$")
			.asArray()
			.containsExactly(ean);
		assertThat(send(ana, "DELETE", "/api/v1/items/" + game + "/codes/" + ean, null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "DELETE", "/api/v1/items/" + game + "/codes/" + ean, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(admin, "DELETE", "/api/v1/items/" + game + "/codes/" + ean, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(titles(lookup)).isEmpty();
	}

	@Test
	void recognizedTextFindsCards() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		String suffix = Long.toString(System.nanoTime(), 36);
		item(GAMING, GAME_TYPE, "Delver of Secrets " + suffix, "{}");
		item(GAMING, GAME_TYPE, "Otro juego " + suffix, "{}");

		// Texto con ruido de OCR: la línea del nombre contiene el título
		String text = "{\"hobby\":\"gaming\",\"text\":\"| Delver of Secrets " + suffix + " 1U\\nCreature — Human Wizard\\n@#\"}";
		MvcTestResult result = send(ana, "POST", "/api/v1/items/scan/text", text);
		assertThat(result).hasStatusOk();
		List<String> found = JsonPath.read(body(result), "$[*].title");
		assertThat(found).first().isEqualTo("Delver of Secrets " + suffix);
		assertThat(found).doesNotContain("Otro juego " + suffix);

		// Con una letra mal reconocida también aparece (parecido por trigramas)
		String typo = "{\"hobby\":\"gaming\",\"text\":\"Dclver of Secrets " + suffix + "\"}";
		assertThat(JsonPath.<List<String>>read(body(send(ana, "POST", "/api/v1/items/scan/text", typo)), "$[*].title"))
			.contains("Delver of Secrets " + suffix);

		assertThat(send(null, "POST", "/api/v1/items/scan/text", text)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(send(ana, "POST", "/api/v1/items/scan/text", "{\"hobby\":\"gaming\",\"text\":\"@@ !!\"}")).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();
	}

	private UUID item(String hobby, String type, String title, String attributes) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes)
				VALUES (:id, CAST(:hobby AS uuid), CAST(:type AS uuid), 1, :title, :slug, 'ADMIN', 'PUBLISHED', CAST(:attrs AS jsonb))
				""")
			.param("id", id)
			.param("hobby", hobby)
			.param("type", type)
			.param("title", title)
			.param("slug", "s-" + id)
			.param("attrs", attributes)
			.update();
		return id;
	}

	private List<String> titles(String uri) {
		return JsonPath.read(body(send(null, "GET", uri, null)), "$[*].title");
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString();
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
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

}
