package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;

import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

/** Pasos comunes de los tests: registrar, verificar e iniciar sesión. */
public final class AuthTestSupport {

	public static final String PASSWORD = "correct-horse-battery";

	public record LoggedIn(String username, String email, String accessToken, Cookie refreshCookie) {

		public String bearer() {
			return "Bearer " + accessToken;
		}

	}

	private final MockMvcTester mvc;

	private final RecordingEmailSender mail;

	public AuthTestSupport(MockMvcTester mvc, RecordingEmailSender mail) {
		this.mvc = mvc;
		this.mail = mail;
	}

	public static String uniqueUsername() {
		return "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
	}

	public MvcTestResult register(String username, String email) {
		return mvc.post()
			.uri("/api/v1/auth/register")
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","username":"%s","password":"%s","language":"es","acceptTerms":true}
					""".formatted(email, username, PASSWORD))
			.exchange();
	}

	public void verify(String email) {
		String token = mail.lastToken(email, "/verify-email").orElseThrow();
		assertThat(mvc.post()
			.uri("/api/v1/auth/verify-email")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"token\":\"%s\"}".formatted(token))).hasStatus(HttpStatus.NO_CONTENT);
	}

	public MvcTestResult login(String identifier, String password) {
		return mvc.post()
			.uri("/api/v1/auth/login")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(identifier, password))
			.exchange();
	}

	public LoggedIn registerVerifyAndLogin() {
		String username = uniqueUsername();
		return registerVerifyAndLogin(username, username + "@test.hobbycenter");
	}

	public LoggedIn registerVerifyAndLogin(String username, String email) {
		assertThat(register(username, email)).hasStatus(HttpStatus.CREATED);
		verify(email);
		MvcTestResult result = login(email, PASSWORD);
		assertThat(result).hasStatusOk();
		return toLoggedIn(username, email, result);
	}

	public static final String ADMIN_EMAIL = "admin@test.hobbycenter";

	/** Admin de los tests (bootstrap SUPER_ADMIN); se registra la primera vez. */
	public LoggedIn admin(org.springframework.jdbc.core.simple.JdbcClient jdbc) {
		boolean exists = jdbc.sql("SELECT count(*) > 0 FROM users WHERE email = :e AND deleted_at IS NULL")
			.param("e", ADMIN_EMAIL)
			.query(Boolean.class)
			.single();
		return exists ? toLoggedIn("bootstrapadmin", ADMIN_EMAIL, login(ADMIN_EMAIL, PASSWORD))
				: registerVerifyAndLogin("bootstrapadmin", ADMIN_EMAIL);
	}

	public static LoggedIn toLoggedIn(String username, String email, MvcTestResult result) {
		MockHttpServletResponse response = result.getResponse();
		String accessToken = JsonPath.read(contentOf(response), "$.accessToken");
		return new LoggedIn(username, email, accessToken, refreshCookieOf(response));
	}

	public static Cookie refreshCookieOf(MockHttpServletResponse response) {
		Cookie cookie = response.getCookie("hc_refresh");
		assertThat(cookie).isNotNull();
		return new Cookie("hc_refresh", cookie.getValue());
	}

	public static String contentOf(MockHttpServletResponse response) {
		try {
			return response.getContentAsString();
		}
		catch (java.io.UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
