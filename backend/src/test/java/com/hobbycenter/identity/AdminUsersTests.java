package com.hobbycenter.identity;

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

@IntegrationTest
class AdminUsersTests {

	static final String ADMIN_EMAIL = "admin@test.hobbycenter";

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
		boolean exists = jdbc.sql("SELECT count(*) > 0 FROM users WHERE email = :e AND deleted_at IS NULL")
			.param("e", ADMIN_EMAIL)
			.query(Boolean.class)
			.single();
		admin = exists
				? AuthTestSupport.toLoggedIn("bootstrapadmin", ADMIN_EMAIL,
						auth.login(ADMIN_EMAIL, AuthTestSupport.PASSWORD))
				: auth.registerVerifyAndLogin("bootstrapadmin", ADMIN_EMAIL);
	}

	@Test
	void bootstrapAdminGetsSuperAdmin() {
		assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, admin.bearer())).hasStatusOk()
			.bodyJson()
			.extractingPath("$.roles")
			.asArray()
			.contains("SUPER_ADMIN", "USER");
	}

	@Test
	void regularUsersCannotAccessAdmin() {
		LoggedIn user = auth.registerVerifyAndLogin();
		assertThat(mvc.get().uri("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void adminSearchesAndSuspendsUsers() {
		LoggedIn user = auth.registerVerifyAndLogin();
		assertThat(mvc.get()
			.uri("/api/v1/admin/users?q={q}", user.username())
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.totalElements").isEqualTo(1);
				assertThat(json).extractingPath("$.content[0].username").isEqualTo(user.username());
			});

		String userId = jdbc.sql("SELECT id::text FROM users WHERE username = :u")
			.param("u", user.username())
			.query(String.class)
			.single();

		assertThat(mvc.patch()
			.uri("/api/v1/admin/users/{id}", userId)
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"status\":\"SUSPENDED\",\"roles\":[\"MODERATOR\"]}")).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.status").isEqualTo("SUSPENDED");
				assertThat(json).extractingPath("$.roles").asArray().containsExactlyInAnyOrder("USER", "MODERATOR");
			});

		// Suspendido: no puede refrescar ni entrar
		assertThat(mvc.post().uri("/api/v1/auth/refresh").cookie(user.refreshCookie()))
			.hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(auth.login(user.email(), AuthTestSupport.PASSWORD)).hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/account-suspended");
	}

	@Test
	void adminListsUsersWithoutFiltersAndByStatus() {
		auth.registerVerifyAndLogin();
		assertThat(mvc.get().uri("/api/v1/admin/users").header(HttpHeaders.AUTHORIZATION, admin.bearer()))
			.hasStatusOk()
			.bodyJson()
			.extractingPath("$.totalElements")
			.asNumber()
			.satisfies(n -> assertThat(n.intValue()).isGreaterThanOrEqualTo(2));
		assertThat(mvc.get()
			.uri("/api/v1/admin/users?status=ACTIVE&page=0&size=5")
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())).hasStatusOk()
			.bodyJson()
			.extractingPath("$.content[*].status")
			.asArray()
			.containsOnly("ACTIVE");
	}

	@Test
	void adminCannotModifyThemselves() {
		String adminId = jdbc.sql("SELECT id::text FROM users WHERE email = :e AND deleted_at IS NULL")
			.param("e", ADMIN_EMAIL)
			.query(String.class)
			.single();
		assertThat(mvc.patch()
			.uri("/api/v1/admin/users/{id}", adminId)
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"status\":\"SUSPENDED\"}")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
	}

}
