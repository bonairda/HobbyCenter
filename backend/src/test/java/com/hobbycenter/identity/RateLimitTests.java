package com.hobbycenter.identity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.hobbycenter.TestMailConfiguration;
import com.hobbycenter.TestcontainersConfiguration;

@SpringBootTest(properties = "hobbycenter.identity.auth-rate-limit-per-minute=3")
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, TestMailConfiguration.class })
class RateLimitTests {

	@Autowired
	MockMvcTester mvc;

	@Test
	void loginIsRateLimitedPerIp() {
		for (int i = 0; i < 3; i++) {
			assertThat(login()).hasStatus(HttpStatus.UNAUTHORIZED);
		}
		assertThat(login()).hasStatus(HttpStatus.TOO_MANY_REQUESTS)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/rate-limited");
	}

	/** Una letra codificada llega al mismo sitio: cuenta para el mismo límite (ADR-207). */
	@Test
	void anEncodedPathDoesNotSkipTheLimit() {
		int limited = 0;
		for (int i = 0; i < 5; i++) {
			limited += login(java.net.URI.create("/api/v1/auth/%6Cogin")).getResponse().getStatus() == 429 ? 1 : 0;
		}
		assertThat(limited).isGreaterThanOrEqualTo(2);
	}

	private org.springframework.test.web.servlet.assertj.MvcTestResult login() {
		return login(java.net.URI.create("/api/v1/auth/login"));
	}

	private org.springframework.test.web.servlet.assertj.MvcTestResult login(java.net.URI uri) {
		return mvc.post()
			.uri(uri)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"identifier\":\"ghost@test.hobbycenter\",\"password\":\"whatever-123\"}")
			.exchange();
	}

}
