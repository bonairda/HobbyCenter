package com.hobbycenter.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.identity.domain.Totp;
import com.jayway.jsonpath.JsonPath;

/** Con la verificación obligatoria, el panel no se abre sin el segundo paso (ADR-093). */
@IntegrationTest
@TestPropertySource(properties = "hobbycenter.security.mfa-required=true")
class MfaEnforcementTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void adminPanelRequiresTwoStepVerification() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		jdbc.sql("DELETE FROM user_mfa WHERE user_id = (SELECT id FROM users WHERE email = :e)")
			.param("e", AuthTestSupport.ADMIN_EMAIL)
			.update();
		admin = AuthTestSupport.toLoggedIn("bootstrapadmin", AuthTestSupport.ADMIN_EMAIL,
				auth.login(AuthTestSupport.ADMIN_EMAIL, AuthTestSupport.PASSWORD));
		assertThat(get(admin.accessToken(), "/api/v1/admin/users")).hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.type").isEqualTo("https://hobbycenter.app/problems/mfa-required");
				assertThat(json).extractingPath("$.enrolled").isEqualTo(false);
			});
		// Ni escribiendo la dirección de otra forma (ADR-207)
		assertThat(mvc.get()
			.uri(java.net.URI.create("/api/v1/%61dmin/users"))
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.accessToken())).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(admin.accessToken(), "/api/v1/me/security/mfa")).bodyJson()
			.extractingPath("$.required")
			.isEqualTo(true);

		// La activa en esta sesión y, al renovar el token, ya entra
		String secret = JsonPath.read(AuthTestSupport.contentOf(mvc.post()
			.uri("/api/v1/me/security/mfa/setup")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.accessToken())
			.exchange()
			.getResponse()), "$.secret");
		assertThat(mvc.post()
			.uri("/api/v1/me/security/mfa/confirm")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.accessToken())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"%s\"}".formatted(Totp.code(secret, Totp.step(Instant.now().getEpochSecond())))))
			.hasStatusOk();
		MvcTestResult refreshed = mvc.post().uri("/api/v1/auth/refresh").cookie(admin.refreshCookie()).exchange();
		String token = JsonPath.read(AuthTestSupport.contentOf(refreshed.getResponse()), "$.accessToken");
		assertThat(get(token, "/api/v1/admin/users")).hasStatusOk();

		// Quién del equipo no la tiene: ni quien ya la activó ni quien no es del equipo
		LoggedIn moderator = auth.registerVerifyAndLogin();
		LoggedIn member = auth.registerVerifyAndLogin();
		jdbc.sql("""
				INSERT INTO user_roles (user_id, role_id)
				SELECT u.id, r.id FROM users u, roles r WHERE u.username = :u AND r.code = 'MODERATOR'
				""").param("u", moderator.username()).update();
		assertThat(get(token, "/api/v1/admin/users?staffWithoutMfa=true&size=100")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.content[*].username")
			.asArray()
			.contains(moderator.username())
			.doesNotContain(member.username(), "bootstrapadmin");

		// Siendo obligatoria, no se puede desactivar
		assertThat(mvc.post()
			.uri("/api/v1/me/security/mfa/disable")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"password\":\"%s\",\"code\":\"%s\"}".formatted(AuthTestSupport.PASSWORD,
					Totp.code(secret, Totp.step(Instant.now().getEpochSecond()) + 1))))
			.hasStatus(HttpStatus.FORBIDDEN);

		// Deja la cuenta como estaba para el resto de pruebas
		jdbc.sql("DELETE FROM user_mfa WHERE user_id = (SELECT id FROM users WHERE email = :e)")
			.param("e", AuthTestSupport.ADMIN_EMAIL)
			.update();
	}

	private MvcTestResult get(String token, String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
	}

}
