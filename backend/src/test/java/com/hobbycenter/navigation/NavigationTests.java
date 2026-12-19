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
