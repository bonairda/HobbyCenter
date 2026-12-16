package com.hobbycenter.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;

/** Sin cuenta no se ve nada; con ella, sí, y siempre se puede entrar o registrarse (ADR-130). */
@IntegrationTest
@TestPropertySource(properties = "hobbycenter.security.login-required=true")
class LoginRequiredTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Test
	void everythingNeedsAnAccount() {
		List<String> reads = List.of("/hobbies", "/hobbies/gaming", "/navigation/public", "/items?hobby=gaming", "/search?q=a",
				"/communities", "/news", "/marketplace/listings", "/shops", "/shop-offers", "/shop-events", "/releases", "/plans",
				"/ai/status", "/announcements/active");
		for (String path : reads) {
			assertThat(mvc.get().uri("/api/v1" + path).exchange()).as(path).hasStatus(HttpStatus.UNAUTHORIZED);
		}
		// Registrarse y entrar funcionan sin sesión
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		for (String path : List.of("/hobbies", "/items?hobby=gaming", "/releases", "/users/" + ana.username())) {
			assertThat(mvc.get().uri("/api/v1" + path).header(HttpHeaders.AUTHORIZATION, ana.bearer()).exchange()).as(path)
				.hasStatusOk();
		}
		assertThat(mvc.get().uri("/api/v1/users/" + ana.username()).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void whatIsNeededToSignInStaysOpen() {
		for (String path : List.of("/api/v1/auth/providers", "/api/v1/system/settings", "/actuator/health")) {
			assertThat(mvc.get().uri(path).exchange()).as(path).hasStatusOk();
		}
		// Una imagen que no existe es un 404, no un 401: se piden sin token
		assertThat(mvc.get().uri("/api/v1/files/00000000-0000-0000-0000-000000000000").exchange())
			.hasStatus(HttpStatus.NOT_FOUND);
	}

}
