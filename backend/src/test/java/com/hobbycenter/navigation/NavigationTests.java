package com.hobbycenter.navigation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;

/** Composición del menú según audiencia, permisos y entitlements. */
@IntegrationTest
class NavigationTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	AuthTestSupport auth;

	@BeforeEach
	void setUp() {
		auth = new AuthTestSupport(mvc, mail);
	}

	@Test
	void visitorsGetOnlyPublicEntries() {
		assertThat(mvc.get().uri("/api/v1/navigation/public").header(HttpHeaders.ACCEPT_LANGUAGE, "en")).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.main[*].label").asArray().contains("Home", "Explore");
				assertThat(json).extractingPath("$.user").asArray().isEmpty();
				assertThat(json).extractingPath("$.admin").asArray().isEmpty();
			});
	}

	@Test
	void usersGetTheirEntriesButNotAdminOnes() {
		LoggedIn user = auth.registerVerifyAndLogin();
		assertThat(mvc.get().uri("/api/v1/me/navigation").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.user[*].route").asArray()
					.contains("/u/" + user.username(), "/settings")
					.doesNotContain("/admin");
				// El menú del avatar agrupa colección y compraventa en submenús (ADR-115)
				assertThat(json).extractingPath("$.user[?(@.route == '#collection')].children[*].route")
					.asArray()
					.contains("/lists", "/goals", "/u/" + user.username() + "/stats");
				assertThat(json).extractingPath("$.user[?(@.route == '#trading')].children[*].route")
					.asArray()
					.contains("/marketplace/me", "/reservations", "/trades");
				assertThat(json).extractingPath("$.user[*].route").asArray().doesNotContain("/lists");
				// ADR-169: lo técnico en «Más opciones», sin repetir lo que ya está en la barra
				assertThat(json).extractingPath("$.user[?(@.route == '#more')].children[*].route")
					.asArray()
					.contains("/proposals", "/dashboards", "/changelog")
					.doesNotContain("/admin");
				assertThat(json).extractingPath("$.user[*].route").asArray().doesNotContain("/messages", "/notifications");
				assertThat(json).extractingPath("$.main[*].route").asArray().contains("/lists").doesNotContain("/changelog");
				assertThat(json).extractingPath("$.admin").asArray().isEmpty();
			});
	}

	/** ADR-292: con la cabecera, todo contesta como a una persona sin permisos. */
	@Test
	void theTeamCanSeeTheAppAsAUser() {
		LoggedIn admin = auth.admin(jdbc);
		assertThat(mvc.get().uri("/api/v1/me/navigation").header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.header("X-View-As", "user")).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.user[*].route").asArray().contains("/settings").doesNotContain("/admin");
				assertThat(json).extractingPath("$.admin").asArray().isEmpty();
			});
		assertThat(mvc.get().uri("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.header("X-View-As", "user")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.get().uri("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, admin.bearer())).hasStatusOk();
	}

	/** ADR-237: vacío no se ofrece; la administración puede ofrecerlo igualmente u ocultarlo. */
	@Test
	void emptyOrHiddenHobbiesAreNotOffered() {
		LoggedIn admin = auth.admin(jdbc);
		String id = jdbc.sql("SELECT id::text FROM hobbies WHERE slug = 'warhammer'").query(String.class).single();
		String was = jdbc.sql("SELECT visibility FROM hobbies WHERE slug = 'warhammer'").query(String.class).single();
		assertThat(jdbc.sql("""
				SELECT count(*) FROM items i JOIN content_types t ON t.id = i.content_type_id
				WHERE t.hobby_id = CAST(:h AS uuid) AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL
				""").param("h", id).query(Long.class).single()).isZero();
		assertHidden(admin, true);
		changeVisibility(admin, id, "VISIBLE");
		assertHidden(admin, false);
		changeVisibility(admin, id, "HIDDEN");
		assertHidden(admin, true);
		changeVisibility(admin, id, was);
		assertThat(mvc.put()
			.uri("/api/v1/admin/hobbies/" + id + "/visibility")
			.header(HttpHeaders.AUTHORIZATION, auth.registerVerifyAndLogin().bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"visibility\":\"HIDDEN\"}")).hasStatus(HttpStatus.FORBIDDEN);
	}

	private void changeVisibility(LoggedIn admin, String id, String visibility) {
		assertThat(mvc.put()
			.uri("/api/v1/admin/hobbies/" + id + "/visibility")
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"visibility\":\"" + visibility + "\"}")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.visibility")
			.isEqualTo(visibility);
	}

	private void assertHidden(LoggedIn who, boolean hidden) {
		for (String uri : new String[] { "/api/v1/me/navigation", "/api/v1/hobbies" }) {
			assertThat(mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer())).hasStatusOk()
				.bodyJson()
				.extractingPath(uri.endsWith("hobbies") ? "$[?(@.slug == 'warhammer')].hidden"
						: "$.hobbies[?(@.slug == 'warhammer')].hidden")
				.asArray()
				.containsExactly(hidden);
		}
	}

	@Test
	void adminsSeeAdministrationEntries() {
		LoggedIn admin = auth.admin(jdbc);
		assertThat(mvc.get().uri("/api/v1/me/navigation").header(HttpHeaders.AUTHORIZATION, admin.bearer()))
			.hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				// La administración, en «Más opciones» del avatar (ADR-169)
				assertThat(json).extractingPath("$.user[?(@.route == '#more')].children[*].route")
					.asArray()
					.contains("/admin");
				// Pantallas dentro de sus áreas (ADR-086)
				assertThat(json).extractingPath("$.admin[*].children[*].route").asArray()
					.contains("/admin/hobbies", "/admin/navigation", "/admin/users", "/admin/settings");
				assertThat(json).extractingPath("$.admin[*].route").asArray().contains("/admin", "#config", "#people");
			});
	}

	@Test
	void adminAreasOnlyShowWhatEachRoleCanOpen() {
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn mod = auth.registerVerifyAndLogin();
		String id = jdbc.sql("SELECT id::text FROM users WHERE username = :u").param("u", mod.username()).query(String.class).single();
		assertThat(mvc.patch()
			.uri("/api/v1/admin/users/{id}", id)
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"status\":\"ACTIVE\",\"roles\":[\"MODERATOR\"]}")).hasStatusOk();
		LoggedIn moderator = AuthTestSupport.toLoggedIn(mod.username(), mod.email(),
				auth.login(mod.email(), AuthTestSupport.PASSWORD));
		assertThat(mvc.get().uri("/api/v1/me/navigation").header(HttpHeaders.AUTHORIZATION, moderator.bearer()))
			.bodyJson()
			.satisfies(json -> {
				// Ve el área de comunidad (reportes) y no la de configuración, que no tiene ninguna pantalla para ella
				assertThat(json).extractingPath("$.admin[*].route").asArray().contains("#community").doesNotContain("#config");
				assertThat(json).extractingPath("$.admin[?(@.route == '#community')].children[*].route").asArray()
					.contains("/admin/reports");
			});
	}

	/** Un hobby de solo seguimiento conserva sus listas, su diario y la importación (ADR-312). */
	@Test
	void eachEntryFollowsItsOwnModule() {
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn user = auth.registerVerifyAndLogin();
		String hobby = jdbc.sql("SELECT id::text FROM hobbies WHERE slug = 'comics'").query(String.class).single();
		String routes = "$.hobbies[?(@.slug == 'comics')].items[*].route";
		try {
			module(admin, hobby, "COLLECTION", false);
			assertThat(mvc.get().uri("/api/v1/me/navigation").header(HttpHeaders.AUTHORIZATION, user.bearer())).bodyJson()
				.extractingPath(routes)
				.asArray()
				.contains("/h/comics/lists", "/h/comics/journal", "/h/comics/collection/import")
				.doesNotContain("/h/comics/collection", "/h/comics/scan");
			assertThat(mvc.get()
				.uri("/api/v1/admin/hobbies/{id}/menu", hobby)
				.header(HttpHeaders.AUTHORIZATION, admin.bearer())).bodyJson()
				.extractingPath("$[?(@.route == '/h/:hobby/lists' || @.route == '/h/:hobby/scan')].moduleEnabled")
				.asArray()
				.containsExactlyInAnyOrder(true, false);
			// Y sus listas no cuentan lo que se tiene
			assertThat(mvc.post()
				.uri("/api/v1/me/lists")
				.header(HttpHeaders.AUTHORIZATION, user.bearer())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Por leer\",\"ranked\":false,\"visibility\":\"PRIVATE\",\"hobby\":\"comics\",\"set\":true}"))
				.hasStatus2xxSuccessful();
			assertThat(mvc.get().uri("/api/v1/me/sets?hobby=comics").header(HttpHeaders.AUTHORIZATION, user.bearer()))
				.bodyJson()
				.satisfies(json -> {
					assertThat(json).extractingPath("$[0].name").isEqualTo("Por leer");
					assertThat(json).extractingPath("$[0].owned").isNull();
				});

			module(admin, hobby, "LISTS", false);
			assertThat(mvc.get().uri("/api/v1/me/navigation").header(HttpHeaders.AUTHORIZATION, user.bearer())).bodyJson()
				.extractingPath(routes)
				.asArray()
				.doesNotContain("/h/comics/lists");
		}
		finally {
			module(admin, hobby, "COLLECTION", true);
			module(admin, hobby, "LISTS", true);
		}
	}

	private void module(LoggedIn admin, String hobby, String code, boolean enabled) {
		assertThat(mvc.put()
			.uri("/api/v1/admin/hobbies/{id}/modules/{code}", hobby, code)
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"enabled\":" + enabled + ",\"config\":{}}")).hasStatusOk();
	}

	@Test
	void featureGatedEntriesFollowEntitlements() {
		LoggedIn admin = auth.admin(jdbc);
		assertThat(mvc.post()
			.uri("/api/v1/admin/menu-items")
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"scope":"MAIN","audience":"AUTHENTICATED","label":{"es":"Exportar"},"route":"/export-test",
					 "requiredFeature":"collection.export_csv","sortOrder":99,"visible":true}
					""")).hasStatus(HttpStatus.CREATED);
		assertThat(mvc.post()
			.uri("/api/v1/admin/menu-items")
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"scope":"MAIN","audience":"AUTHENTICATED","label":{"es":"Premium"},"route":"/premium-test",
					 "requiredFeature":"feature.nobody.has","sortOrder":98,"visible":true}
					""")).hasStatus(HttpStatus.CREATED);

		LoggedIn user = auth.registerVerifyAndLogin();
		assertThat(mvc.get().uri("/api/v1/me/navigation").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.hasStatusOk()
			.bodyJson()
			.extractingPath("$.main[*].route")
			.asArray()
			.contains("/export-test")
			.doesNotContain("/premium-test");
		assertThat(mvc.get().uri("/api/v1/navigation/public")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.main[*].route")
			.asArray()
			.doesNotContain("/export-test");
	}

	@Test
	void menuRoutesMustBeInternal() {
		LoggedIn admin = auth.admin(jdbc);
		assertThat(mvc.post()
			.uri("/api/v1/admin/menu-items")
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"scope\":\"MAIN\",\"label\":{\"es\":\"Fuera\"},\"route\":\"https://evil.example\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
	}

}
