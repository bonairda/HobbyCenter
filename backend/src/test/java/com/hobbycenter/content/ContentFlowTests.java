package com.hobbycenter.content;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/**
 * Criterio de aceptación de la Fase 4: un item propuesto pasa por revisión, se
 * publica y se encuentra por título y por filtro de atributo.
 */
@IntegrationTest
class ContentFlowTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	AuthTestSupport auth;

	LoggedIn admin;

	String slug;

	@BeforeEach
	void setUp() {
		auth = new AuthTestSupport(mvc, mail);
		admin = auth.admin(jdbc);
		slug = "bg-" + UUID.randomUUID().toString().substring(0, 8);
		String hobbyId = id(send(admin, "POST", "/api/v1/admin/hobbies", """
				{"slug":"%s","name":{"es":"Juegos de mesa"}}
				""".formatted(slug)));
		String typeId = id(send(admin, "POST", "/api/v1/admin/hobbies/" + hobbyId + "/content-types",
				"{\"code\":\"GAME\",\"name\":{\"es\":\"Juego\"}}"));
		String draftId = id(send(admin, "POST", "/api/v1/admin/content-types/" + typeId + "/schemas", "{}"));
		assertThat(send(admin, "PUT", "/api/v1/admin/schemas/" + draftId, """
				{"attributes":[
				  {"key":"players","label":{"es":"Jugadores"},"type":"INTEGER","required":true,"filterable":true},
				  {"key":"mechanics","label":{"es":"Mecánicas"},"type":"MULTI_ENUM","filterable":true,"searchable":true,
				   "options":[{"value":"DECK","label":{"es":"Construcción de mazos"}},{"value":"COOP","label":{"es":"Cooperativo"}}]},
				  {"key":"designer","label":{"es":"Diseñador"},"type":"STRING","searchable":true}
				]}
				""")).hasStatusOk();
		assertThat(send(admin, "POST", "/api/v1/admin/schemas/" + draftId + "/publish", "{}")).hasStatusOk();
		send(admin, "POST", "/api/v1/admin/hobbies/" + hobbyId + "/categories",
				"{\"slug\":\"strategy\",\"name\":{\"es\":\"Estrategia\"}}");
		send(admin, "POST", "/api/v1/admin/hobbies/" + hobbyId + "/tags", "{\"slug\":\"classic\",\"name\":{\"es\":\"Clásico\"}}");
		assertThat(send(admin, "POST", "/api/v1/admin/hobbies/" + hobbyId + "/activate", "{}")).hasStatusOk();
	}

	@Test
	void proposedItemIsReviewedPublishedAndFound() throws IOException {
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn other = auth.registerVerifyAndLogin();

		// Sube la portada
		MvcTestResult upload = mvc.post()
			.uri("/api/v1/files")
			.multipart()
			.file(new MockMultipartFile("file", "cover.png", "image/png", png()))
			.header(HttpHeaders.AUTHORIZATION, ana.bearer())
			.exchange();
		assertThat(upload).hasStatus(HttpStatus.CREATED).bodyJson().extractingPath("$.width").isEqualTo(4);
		String fileId = id(upload);
		assertThat(mvc.get().uri("/api/v1/files/" + fileId)).hasStatus(HttpStatus.FOUND);

		String categoryId = JsonPath.read(body(mvc.get().uri("/api/v1/hobbies/{s}/categories", slug).exchange()),
				"$[0].id");

		// Atributos inválidos: error por campo
		assertThat(send(ana, "POST", "/api/v1/items", """
				{"hobby":"%s","type":"GAME","title":"Sin jugadores","attributes":{"mechanics":["NOPE"]}}
				""".formatted(slug))).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.errors[*].field")
			.asArray()
			.contains("attributes.players", "attributes.mechanics");

		MvcTestResult proposed = send(ana, "POST", "/api/v1/items", """
				{"hobby":"%s","type":"GAME","title":"Dominion: Intriga",
				 "attributes":{"players":4,"mechanics":["DECK"],"designer":"Donald X. Vaccarino"},
				 "coverFileId":"%s","categoryIds":["%s"],"tags":["classic"]}
				""".formatted(slug, fileId, categoryId));
		assertThat(proposed).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.status").isEqualTo("PENDING_REVIEW");
			assertThat(json).extractingPath("$.slug").isEqualTo("dominion-intriga");
			assertThat(json).extractingPath("$.canEdit").isEqualTo(true);
		});
		String itemId = id(proposed);

		// Pendiente: no es público, solo lo ven su autor y moderación
		assertThat(mvc.get().uri("/api/v1/items/" + itemId)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(other, "GET", "/api/v1/items/" + itemId, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, "GET", "/api/v1/items/" + itemId, null)).hasStatusOk();
		search("q=dominion").extractingPath("$.totalElements").isEqualTo(0);
		assertThat(send(ana, "GET", "/api/v1/me/proposals/hobbies", null)).bodyJson()
			.extractingPath("$[0].count")
			.isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/proposals", null)).hasStatusOk()
			.bodyJson()
			.extractingPath("$.content[0].id")
			.isEqualTo(itemId);

		// Un usuario normal no modera
		assertThat(send(ana, "POST", "/api/v1/admin/items/" + itemId + "/publish", "{}"))
			.hasStatus(HttpStatus.FORBIDDEN);

		// Cola de revisión
		assertThat(send(admin, "GET", "/api/v1/admin/items/pending?hobby=" + slug, null)).hasStatusOk()
			.bodyJson()
			.extractingPath("$.content[*].id")
			.asArray()
			.containsExactly(itemId);

		// El autor corrige su propuesta (If-Match con la versión)
		assertThat(mvc.patch()
			.uri("/api/v1/items/" + itemId)
			.header(HttpHeaders.AUTHORIZATION, ana.bearer())
			.header(HttpHeaders.IF_MATCH, "\"99\"")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"title\":\"X\"}")).hasStatus(HttpStatus.CONFLICT);
		assertThat(send(ana, "PATCH", "/api/v1/items/" + itemId, "{\"description\":\"Expansión de Dominion\"}"))
			.hasStatusOk();

		assertThat(send(admin, "POST", "/api/v1/admin/items/" + itemId + "/publish", "{}")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.status")
			.isEqualTo("PUBLISHED");

		// Publicado: visible, el autor ya no lo edita
		assertThat(mvc.get().uri("/api/v1/items/" + itemId)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.categories[0].slug").isEqualTo("strategy");
			assertThat(json).extractingPath("$.tags[0].slug").isEqualTo("classic");
			assertThat(json).extractingPath("$.coverUrl").isEqualTo("/api/v1/files/" + fileId);
		});
		assertThat(send(ana, "PATCH", "/api/v1/items/" + itemId, "{\"title\":\"Otro\"}"))
			.hasStatus(HttpStatus.FORBIDDEN);

		// Se encuentra por título (prefijo, sin acentos), por atributo buscable y por filtros
		search("q=domin").extractingPath("$.content[0].id").isEqualTo(itemId);
		search("q=intriga").extractingPath("$.totalElements").isEqualTo(1);
		search("q=vaccarino").extractingPath("$.totalElements").isEqualTo(1);
		search("q=construccion").extractingPath("$.totalElements").isEqualTo(1);
		search("type=GAME&attr=players:3..5").extractingPath("$.totalElements").isEqualTo(1);
		search("type=GAME&attr=players:5..").extractingPath("$.totalElements").isEqualTo(0);
		search("type=GAME&attr=mechanics:DECK|COOP").extractingPath("$.totalElements").isEqualTo(1);
		search("type=GAME&attr=mechanics:COOP").extractingPath("$.totalElements").isEqualTo(0);
		search("category=strategy&tag=classic").extractingPath("$.totalElements").isEqualTo(1);
		assertThat(mvc.get().uri("/api/v1/items?hobby=" + slug + "&type=GAME&attr=designer:x"))
			.hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/attribute-not-filterable");
		assertThat(mvc.get().uri("/api/v1/items/autocomplete?q=domi&hobby=" + slug)).hasStatusOk()
			.bodyJson()
			.extractingPath("$[0].title")
			.isEqualTo("Dominion: Intriga");
	}

	@Test
	void rejectedProposalsAndDuplicatesAreHandled() {
		LoggedIn ana = auth.registerVerifyAndLogin();
		String canonical = id(send(admin, "POST", "/api/v1/admin/items", """
				{"hobby":"%s","type":"GAME","title":"Catan","attributes":{"players":4}}
				""".formatted(slug)));
		search("q=catan").extractingPath("$.totalElements").isEqualTo(1);

		String duplicate = id(send(ana, "POST", "/api/v1/items", """
				{"hobby":"%s","type":"GAME","title":"Catan","attributes":{"players":4}}
				""".formatted(slug)));
		assertThat(send(ana, "GET", "/api/v1/items/" + duplicate, null)).bodyJson()
			.extractingPath("$.slug")
			.isEqualTo("catan-2");

		assertThat(send(admin, "POST", "/api/v1/admin/items/" + duplicate + "/merge",
				"{\"targetId\":\"%s\"}".formatted(canonical))).hasStatusOk()
			.bodyJson()
			.extractingPath("$.mergedIntoId")
			.isEqualTo(canonical);

		String bad = id(send(ana, "POST", "/api/v1/items", """
				{"hobby":"%s","type":"GAME","title":"Spam","attributes":{"players":1}}
				""".formatted(slug)));
		assertThat(send(admin, "POST", "/api/v1/admin/items/" + bad + "/reject", "{\"reason\":\"No es un juego\"}"))
			.hasStatusOk()
			.bodyJson()
			.extractingPath("$.reviewNote")
			.isEqualTo("No es un juego");
		// Editar una propuesta rechazada la reenvía a revisión
		assertThat(send(ana, "PATCH", "/api/v1/items/" + bad, "{\"title\":\"Ya no es spam\"}")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.status")
			.isEqualTo("PENDING_REVIEW");

		// Relaciones
		String expansion = id(send(admin, "POST", "/api/v1/admin/items", """
				{"hobby":"%s","type":"GAME","title":"Catan: Navegantes","attributes":{"players":4}}
				""".formatted(slug)));
		assertThat(send(admin, "POST", "/api/v1/admin/items/" + expansion + "/relations",
				"{\"targetId\":\"%s\",\"type\":\"EXPANSION_OF\"}".formatted(canonical)))
			.hasStatus(HttpStatus.CREATED);
		assertThat(mvc.get().uri("/api/v1/items/" + canonical)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.relations[0].direction").isEqualTo("INCOMING");
			assertThat(json).extractingPath("$.relations[0].item.id").isEqualTo(expansion);
		});

		// Auditoría de la moderación
		assertThat(jdbc.sql("SELECT count(*) FROM audit_logs WHERE action = 'item.merged' AND target_id = :id")
			.param("id", UUID.fromString(duplicate))
			.query(Long.class)
			.single()).isEqualTo(1);
	}

	@Test
	void onlyImagesAreAccepted() {
		LoggedIn ana = auth.registerVerifyAndLogin();
		assertThat(mvc.post()
			.uri("/api/v1/files")
			.multipart()
			.file(new MockMultipartFile("file", "evil.png", "image/png", "<script>".getBytes()))
			.header(HttpHeaders.AUTHORIZATION, ana.bearer())).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/unsupported-file-type");
		assertThat(mvc.post()
			.uri("/api/v1/files")
			.multipart()
			.file(new MockMultipartFile("file", "a.png", "image/png", new byte[] { 1 }))).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	private org.springframework.test.json.AbstractJsonContentAssert<?> search(String query) {
		MvcTestResult result = mvc.get().uri("/api/v1/items?hobby=" + slug + "&" + query).exchange();
		assertThat(result).hasStatusOk();
		return assertThat(result).bodyJson();
	}

	private static byte[] png() throws IOException {
		BufferedImage image = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return out.toByteArray();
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

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private static String id(MvcTestResult result) {
		return JsonPath.read(body(result), "$.id");
	}

}
