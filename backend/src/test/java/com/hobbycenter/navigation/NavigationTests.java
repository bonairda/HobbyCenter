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
				assertThat(json).extractingPath("$.user[*].route").asArray().contains("/admin");
				assertThat(json).extractingPath("$.admin[*].route").asArray()
					.contains("/admin/hobbies", "/admin/navigation", "/admin/users", "/admin/settings");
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
