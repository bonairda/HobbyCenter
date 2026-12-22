package com.hobbycenter.identity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;

/** Muchas contraseñas falladas en una cuenta la paran un rato, vengan de donde vengan (ADR-207). */
@IntegrationTest
class LoginLockTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Test
	void manyWrongPasswordsStopOnlyThatAccount() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		var ana = auth.registerVerifyAndLogin();
		var bob = auth.registerVerifyAndLogin();
		// Acertar no gasta intentos
		assertThat(login(ana.email(), AuthTestSupport.PASSWORD)).hasStatusOk();
		for (int i = 0; i < 20; i++) {
			assertThat(login(ana.email(), "no-es-esta-" + i)).hasStatus(HttpStatus.UNAUTHORIZED);
		}
		assertThat(login(ana.email(), AuthTestSupport.PASSWORD)).hasStatus(HttpStatus.TOO_MANY_REQUESTS)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/login-locked");
		assertThat(login(bob.email(), AuthTestSupport.PASSWORD)).hasStatusOk();
	}

	private MvcTestResult login(String who, String password) {
		return mvc.post()
			.uri("/api/v1/auth/login")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(who, password))
			.exchange();
	}

}
