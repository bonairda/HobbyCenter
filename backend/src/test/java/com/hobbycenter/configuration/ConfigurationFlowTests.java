package com.hobbycenter.configuration;

import static org.assertj.core.api.Assertions.assertThat;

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
 * Criterio de aceptación de la Fase 3: desde administración se crea un hobby con
 * un tipo de contenido y un schema publicado, se activa y aparece en la lista
 * pública y en el menú sin tocar código.
 */
@IntegrationTest
class ConfigurationFlowTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	AuthTestSupport auth;

	LoggedIn admin;

	@BeforeEach
	void setUp() {
		auth = new AuthTestSupport(mvc, mail);
		admin = auth.admin(jdbc);
	}

	@Test
	void hobbyIsConfiguredPublishedAndShownWithoutCode() {
		String slug = "boardgames-" + UUID.randomUUID().toString().substring(0, 8);

		String hobbyId = id(post("/api/v1/admin/hobbies", """
				{"slug":"%s","name":{"es":"Juegos de mesa","en":"Board games"},"icon":"casino","color":"#7a3cff","sortOrder":5}
				""".formatted(slug)));

		// Sin tipo publicado no se puede activar
		assertThat(post("/api/v1/admin/hobbies/" + hobbyId + "/activate", "{}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/hobby-not-ready");

		String typeId = id(post("/api/v1/admin/hobbies/" + hobbyId + "/content-types", """
				{"code":"GAME","name":{"es":"Juego","en":"Game"},"icon":"casino","collectible":true,"trackable":true}
				"""));
		String draftId = id(post("/api/v1/admin/content-types/" + typeId + "/schemas", "{}"));

		assertThat(put("/api/v1/admin/schemas/" + draftId, """
				{"attributes":[
				  {"key":"players","label":{"es":"Jugadores","en":"Players"},"type":"INTEGER","required":true,
				   "rules":{"min":1,"max":12},"filterable":true},
				  {"key":"mechanics","label":{"es":"Mecánicas"},"type":"MULTI_ENUM",
				   "options":[{"value":"DECK","label":{"es":"Construcción de mazos"}},{"value":"COOP","label":{"es":"Cooperativo"}}]}
				]}
				""")).hasStatusOk().bodyJson().extractingPath("$.attributes[*].key").asArray()
			.containsExactly("players", "mechanics");

		// Validación de valores de ejemplo (vista previa del editor)
		assertThat(post("/api/v1/admin/schemas/" + draftId + "/validate", """
				{"values":{"players":20,"mechanics":["NOPE"]}}
				""")).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.valid").isEqualTo(false);
			assertThat(json).extractingPath("$.errors[*].code").asArray()
				.containsExactlyInAnyOrder("ABOVE_MAX", "INVALID_OPTION");
		});

		assertThat(post("/api/v1/admin/schemas/" + draftId + "/publish", "{}")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.status")
			.isEqualTo("PUBLISHED");

		// Un schema publicado es inmutable
		assertThat(put("/api/v1/admin/schemas/" + draftId, "{\"attributes\":[]}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

		assertThat(post("/api/v1/admin/hobbies/" + hobbyId + "/activate", "{}")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.status")
			.isEqualTo("ACTIVE");

		// Público: lista, detalle y schema resueltos al idioma pedido
		assertThat(mvc.get().uri("/api/v1/hobbies").header(HttpHeaders.ACCEPT_LANGUAGE, "en")).hasStatusOk()
			.bodyJson()
			.extractingPath("$[?(@.slug == '%s')].name".formatted(slug))
			.asArray()
			.containsExactly("Board games");
		assertThat(mvc.get().uri("/api/v1/hobbies/{slug}", slug)).hasStatusOk()
			.bodyJson()
			.extractingPath("$.contentTypes[0].attributeCount")
			.isEqualTo(2);
		assertThat(mvc.get()
			.uri("/api/v1/hobbies/{slug}/content-types/GAME/schema", slug)
			.header(HttpHeaders.ACCEPT_LANGUAGE, "en")).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.attributes[0].label").isEqualTo("Players");
				// sin traducción al inglés se usa el español
				assertThat(json).extractingPath("$.attributes[1].label").isEqualTo("Mecánicas");
			});

		// Menú público: el hobby aparece con su entrada "Inicio del hobby" ya resuelta
		assertThat(mvc.get().uri("/api/v1/navigation/public")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.hobbies[?(@.slug == '%s')].items[0].route".formatted(slug))
			.asArray()
			.containsExactly("/h/" + slug);

		// Un borrador nuevo parte de la versión publicada
		String draft2 = id(post("/api/v1/admin/content-types/" + typeId + "/schemas", "{}"));
		assertThat(mvc.get().uri("/api/v1/admin/schemas/" + draft2).header(HttpHeaders.AUTHORIZATION, admin.bearer()))
			.hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.version").isEqualTo(2);
				assertThat(json).extractingPath("$.attributes").asArray().hasSize(2);
			});
		assertThat(post("/api/v1/admin/content-types/" + typeId + "/schemas", "{}")).hasStatus(HttpStatus.CONFLICT);
		// Guardar el borrador conservando claves existentes (regresión: único schema_id+key)
		assertThat(put("/api/v1/admin/schemas/" + draft2, """
				{"attributes":[
				  {"key":"players","label":{"es":"Jugadores"},"type":"INTEGER","required":true,"filterable":true},
				  {"key":"designer","label":{"es":"Diseñador"},"type":"STRING","searchable":true}
				]}
				""")).hasStatusOk().bodyJson().extractingPath("$.attributes[*].key").asArray()
			.containsExactly("players", "designer");

		// Archivar lo saca de la lista pública
		assertThat(post("/api/v1/admin/hobbies/" + hobbyId + "/archive", "{}")).hasStatusOk();
		assertThat(mvc.get().uri("/api/v1/hobbies/{slug}", slug)).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void schemaDefinitionsAreValidated() {
		String hobbyId = id(post("/api/v1/admin/hobbies", """
				{"slug":"h-%s","name":{"es":"Test"}}
				""".formatted(UUID.randomUUID().toString().substring(0, 8))));
		String typeId = id(post("/api/v1/admin/hobbies/" + hobbyId + "/content-types",
				"{\"code\":\"CARD\",\"name\":{\"es\":\"Carta\"}}"));
		String draftId = id(post("/api/v1/admin/content-types/" + typeId + "/schemas", "{}"));

		assertThat(put("/api/v1/admin/schemas/" + draftId, """
				{"attributes":[{"key":"rarity","label":{"es":"Rareza"},"type":"ENUM",
				  "options":[{"value":"R","label":{"es":"Rara"}},{"value":"R","label":{"es":"Rara"}}]}]}
				""")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(put("/api/v1/admin/schemas/" + draftId, """
				{"attributes":[{"key":"a","label":{"es":"A"},"type":"STRING"},{"key":"a","label":{"es":"B"},"type":"STRING"}]}
				""")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(put("/api/v1/admin/schemas/" + draftId, """
				{"attributes":[{"key":"Bad Key","label":{"es":"X"},"type":"STRING"}]}
				""")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(put("/api/v1/admin/schemas/" + draftId, """
				{"attributes":[{"key":"name","label":{"en":"Only english"},"type":"STRING"}]}
				""")).hasStatus(HttpStatus.BAD_REQUEST);
		// Publicar un schema vacío no está permitido
		assertThat(post("/api/v1/admin/schemas/" + draftId + "/publish", "{}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(post("/api/v1/admin/hobbies/" + hobbyId + "/content-types",
				"{\"code\":\"CARD\",\"name\":{\"es\":\"Otra\"}}")).hasStatus(HttpStatus.CONFLICT);
		// Sin opciones es una lista abierta (ADR-139); con opciones repetidas, no (arriba)
		assertThat(put("/api/v1/admin/schemas/" + draftId, """
				{"attributes":[{"key":"rarity","label":{"es":"Rareza"},"type":"ENUM"}]}
				""")).hasStatusOk();
	}

	@Test
	void categoriesFormATreeWithoutCycles() {
		String hobbyId = id(post("/api/v1/admin/hobbies", """
				{"slug":"c-%s","name":{"es":"Cat"}}
				""".formatted(UUID.randomUUID().toString().substring(0, 8))));
		String root = id(post("/api/v1/admin/hobbies/" + hobbyId + "/categories",
				"{\"slug\":\"rpg\",\"name\":{\"es\":\"Rol\"}}"));
		String child = id(post("/api/v1/admin/hobbies/" + hobbyId + "/categories",
				"{\"slug\":\"jrpg\",\"name\":{\"es\":\"JRPG\"},\"parentId\":\"%s\"}".formatted(root)));
		assertThat(put("/api/v1/admin/categories/" + root,
				"{\"slug\":\"rpg\",\"name\":{\"es\":\"Rol\"},\"parentId\":\"%s\"}".formatted(child)))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(post("/api/v1/admin/hobbies/" + hobbyId + "/categories", "{\"slug\":\"rpg\",\"name\":{\"es\":\"X\"}}"))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(mvc.delete().uri("/api/v1/admin/categories/" + root).header(HttpHeaders.AUTHORIZATION, admin.bearer()))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
	}

	/** Los hobbies se colocan arrastrando: se guarda el orden entero (ADR-381). */
	@Test
	void hobbiesAreOrdered() {
		List<String> before = JsonPath.read(AuthTestSupport.contentOf(mvc.get()
			.uri("/api/v1/admin/hobbies")
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.exchange()
			.getResponse()), "$[*].id");
		List<String> wanted = new java.util.ArrayList<>(before);
		java.util.Collections.reverse(wanted);
		assertThat(JsonPath.<List<String>>read(order(wanted), "$[*].id")).isEqualTo(wanted);
		assertThat(JsonPath.<List<String>>read(order(before), "$[*].id")).isEqualTo(before);
		assertThat(put("/api/v1/admin/hobbies/order", "{\"ids\":[\"" + java.util.UUID.randomUUID() + "\"]}"))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(put("/api/v1/admin/hobbies/order", "{\"ids\":[]}")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	private String order(List<String> ids) {
		MvcTestResult result = put("/api/v1/admin/hobbies/order", "{\"ids\":[\"" + String.join("\",\"", ids) + "\"]}");
		assertThat(result).hasStatusOk();
		return AuthTestSupport.contentOf(result.getResponse());
	}

	@Test
	void regularUsersCannotChangeConfiguration() {
		LoggedIn user = auth.registerVerifyAndLogin();
		assertThat(mvc.post()
			.uri("/api/v1/admin/hobbies")
			.header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"slug\":\"nope\",\"name\":{\"es\":\"No\"}}")).hasStatus(HttpStatus.FORBIDDEN);
	}

	/** Página de contacto (ADR-261): sin sesión, con lo que pone la administración. */
	@Test
	void contactIsConfiguredByAdmins() {
		assertThat(put("/api/v1/admin/system-settings/contact.email", "{\"value\":\"no es un correo\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(put("/api/v1/admin/system-settings/contact.email", "{\"value\":\"a@b.es?bcc=otro@b.es\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		try {
			assertThat(put("/api/v1/admin/system-settings/contact.email", "{\"value\":\" hola@hobbycenter.test \"}"))
				.hasStatusOk();
			assertThat(put("/api/v1/admin/system-settings/contact.text", "{\"value\":{\"es\":\"Escríbenos\",\"fr\":\"x\"}}"))
				.hasStatusOk();
			assertThat(mvc.get().uri("/api/v1/system/settings")).hasStatusOk().bodyJson().satisfies(json -> {
				assertThat(json).extractingPath("$.contactEmail").isEqualTo("hola@hobbycenter.test");
				assertThat(json).extractingPath("$.contactText").isEqualTo("Escríbenos");
			});
		}
		finally {
			put("/api/v1/admin/system-settings/contact.email", "{\"value\":\"\"}");
			put("/api/v1/admin/system-settings/contact.text", "{\"value\":{}}");
		}
		assertThat(mvc.get().uri("/api/v1/system/settings")).hasStatusOk()
			.bodyJson()
			.doesNotHavePath("$.contactText.es");
	}

	@Test
	void closedRegistrationRejectsNewAccounts() {
		try {
			assertThat(put("/api/v1/admin/system-settings/registration.open", "{\"value\":false}")).hasStatusOk();
			assertThat(mvc.get().uri("/api/v1/system/settings")).hasStatusOk()
				.bodyJson()
				.extractingPath("$.registrationOpen")
				.isEqualTo(false);
			String username = AuthTestSupport.uniqueUsername();
			assertThat(auth.register(username, username + "@test.hobbycenter")).hasStatus(HttpStatus.FORBIDDEN)
				.bodyJson()
				.extractingPath("$.type")
				.isEqualTo("https://hobbycenter.app/problems/registration-closed");
		}
		finally {
			put("/api/v1/admin/system-settings/registration.open", "{\"value\":true}");
		}
	}

	private MvcTestResult post(String uri, String body) {
		return mvc.post()
			.uri(uri)
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	private MvcTestResult put(String uri, String body) {
		return mvc.put()
			.uri(uri)
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

	private static String id(MvcTestResult result) {
		assertThat(result.getResponse().getStatus()).as(AuthTestSupport.contentOf(result.getResponse()))
			.isEqualTo(HttpStatus.CREATED.value());
		return JsonPath.read(AuthTestSupport.contentOf(result.getResponse()), "$.id");
	}

}
