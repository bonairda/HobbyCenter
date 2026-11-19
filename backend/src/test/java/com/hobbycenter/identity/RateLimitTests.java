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

	private org.springframework.test.web.servlet.assertj.MvcTestResult login() {
		return mvc.post()
			.uri("/api/v1/auth/login")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"identifier\":\"ghost@test.hobbycenter\",\"password\":\"whatever-123\"}")
			.exchange();
	}

}
