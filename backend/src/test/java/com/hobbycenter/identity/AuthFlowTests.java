package com.hobbycenter.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;

import jakarta.servlet.http.Cookie;

/**
 * Criterio de aceptación de la Fase 2: registro → verificación → login → refresh
 * → logout, más reset de contraseña y gestión de la cuenta.
 */
@IntegrationTest
class AuthFlowTests {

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

	private String lastMail(String to) {
		return mail.sent().stream().filter(m -> m.to().equals(to)).reduce((a, b) -> b).orElseThrow().textBody();
	}

	/** Quien se registra desde un enlace que le pasaron vuelve a él desde el correo; a otra web, nunca (ADR-315). */
	@Test
	void theEmailRemembersWhereToGoBack() {
		String email = AuthTestSupport.uniqueUsername() + "@test.hobbycenter";
		String register = """
				{"email":"%s","username":"%s","password":"%s","language":"es","acceptTerms":true,"returnUrl":"/c/pokemon?x=1"}
				""".formatted(email, AuthTestSupport.uniqueUsername(), AuthTestSupport.PASSWORD);
		assertThat(mvc.post().uri("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(register))
			.hasStatus(HttpStatus.CREATED);
		assertThat(lastMail(email)).contains("&returnUrl=%2Fc%2Fpokemon%3Fx%3D1");

		assertThat(mvc.post()
			.uri("/api/v1/auth/verify-email/resend")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"returnUrl\":\"//example.com\"}".formatted(email)))
			.hasStatus2xxSuccessful();
		assertThat(lastMail(email)).contains("/verify-email?token=")
			.doesNotContain("returnUrl");
	}

	@Test
	void fullRegistrationAndSessionFlow() {
		String username = AuthTestSupport.uniqueUsername();
		String email = username + "@test.hobbycenter";

		assertThat(auth.register(username, email)).hasStatus(HttpStatus.CREATED)
			.bodyJson()
			.extractingPath("$.status")
			.isEqualTo("PENDING_VERIFICATION");

		// Sin verificar no se puede entrar
		assertThat(auth.login(email, AuthTestSupport.PASSWORD)).hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/email-not-verified");

		auth.verify(email);

		// Login con username en mayúsculas (se normaliza)
		MvcTestResult login = auth.login(username.toUpperCase(), AuthTestSupport.PASSWORD);
		assertThat(login).hasStatusOk().bodyJson().extractingPath("$.tokenType").isEqualTo("Bearer");
		// Cookie de refresh (además de la del dispositivo, ADR-093)
		assertThat(login.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).anySatisfy(c -> assertThat(c)
			.startsWith("hc_refresh=")
			.contains("HttpOnly")
			.contains("SameSite=Strict")
			.contains("Path=/api/v1/auth"));
		LoggedIn session = AuthTestSupport.toLoggedIn(username, email, login);

		// /me con plan FREE y límites de ADR-014
		assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, session.bearer())).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.username").isEqualTo(username);
				assertThat(json).extractingPath("$.roles").asArray().containsExactly("USER");
				assertThat(json).extractingPath("$.entitlements.plan").isEqualTo("FREE");
				assertThat(json).extractingPath("$.entitlements.features['collection.max_items'].limit")
					.isEqualTo(5000);
				assertThat(json).extractingPath("$.settings.language").isEqualTo("es");
			});

		// Refresh rota el token
		MvcTestResult refreshed = refresh(session.refreshCookie());
		assertThat(refreshed).hasStatusOk();
		Cookie rotated = AuthTestSupport.refreshCookieOf(refreshed.getResponse());
		assertThat(rotated.getValue()).isNotEqualTo(session.refreshCookie().getValue());

		// Reutilizar el token viejo revoca toda la familia (también el nuevo)
		assertThat(refresh(session.refreshCookie())).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(refresh(rotated)).hasStatus(HttpStatus.UNAUTHORIZED);

		// Nueva sesión y logout
		LoggedIn second = AuthTestSupport.toLoggedIn(username, email, auth.login(email, AuthTestSupport.PASSWORD));
		assertThat(mvc.post().uri("/api/v1/auth/logout").cookie(second.refreshCookie()))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(refresh(second.refreshCookie())).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	@Test
	void auditLogRecordsLogin() throws InterruptedException {
		LoggedIn user = auth.registerVerifyAndLogin();
		String userId = jdbc.sql("SELECT id::text FROM users WHERE username = :u")
			.param("u", user.username())
			.query(String.class)
			.single();
		// Los listeners de auditoría son asíncronos (tras commit)
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		long count = 0;
		while (Instant.now().isBefore(deadline)) {
			count = jdbc.sql("SELECT count(*) FROM audit_logs WHERE action = 'auth.login' AND target_id = CAST(:id AS uuid)")
				.param("id", userId)
				.query(Long.class)
				.single();
			if (count > 0) {
				break;
			}
			Thread.sleep(100);
		}
		assertThat(count).isEqualTo(1);
	}

	@Test
	void wrongPasswordAndDuplicatesAreRejected() {
		LoggedIn user = auth.registerVerifyAndLogin();
		assertThat(auth.login(user.email(), "wrong-password-123")).hasStatus(HttpStatus.UNAUTHORIZED)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/invalid-credentials");
		assertThat(auth.register(AuthTestSupport.uniqueUsername(), user.email().toUpperCase()))
			.hasStatus(HttpStatus.CONFLICT)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/email-taken");
		assertThat(auth.register(user.username(), "other-" + user.email())).hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void registrationIsValidated() {
		assertThat(mvc.post().uri("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
				{"email":"not-an-email","username":"a","password":"short","language":"fr","acceptTerms":false}
				""")).hasStatus(HttpStatus.BAD_REQUEST)
			.bodyJson()
			.extractingPath("$.errors")
			.asArray()
			.hasSize(5);
	}

	@Test
	void passwordResetRevokesSessionsAndChangesPassword() {
		LoggedIn user = auth.registerVerifyAndLogin();
		assertThat(mvc.post()
			.uri("/api/v1/auth/password/forgot")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\"}".formatted(user.email()))).hasStatus(HttpStatus.NO_CONTENT);
		String token = mail.lastToken(user.email(), "/reset-password").orElseThrow();
		assertThat(mvc.post()
			.uri("/api/v1/auth/password/reset")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"token\":\"%s\",\"password\":\"a-brand-new-password\"}".formatted(token)))
			.hasStatus(HttpStatus.NO_CONTENT);
		// El token es de un solo uso
		assertThat(mvc.post()
			.uri("/api/v1/auth/password/reset")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"token\":\"%s\",\"password\":\"another-new-password\"}".formatted(token)))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(refresh(user.refreshCookie())).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(auth.login(user.email(), AuthTestSupport.PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(auth.login(user.email(), "a-brand-new-password")).hasStatusOk();
	}

	@Test
	void forgotPasswordDoesNotRevealUnknownEmails() {
		assertThat(mvc.post()
			.uri("/api/v1/auth/password/forgot")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"nobody@test.hobbycenter\"}")).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void profileSettingsAndPublicProfile() {
		LoggedIn user = auth.registerVerifyAndLogin();
		assertThat(mvc.patch()
			.uri("/api/v1/me/profile")
			.header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"displayName":"Ada","bio":"Coleccionista","location":"Madrid","visibility":"PUBLIC"}
					""")).hasStatusOk().bodyJson().extractingPath("$.displayName").isEqualTo("Ada");

		assertThat(mvc.patch()
			.uri("/api/v1/me/settings")
			.header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"language":"en","theme":"DARK","timezone":"Europe/London",
					 "privacy":{"showCollection":false,"showWishlist":true,"showLists":true,"showActivity":false}}
					""")).hasStatusOk().bodyJson().satisfies(json -> {
				assertThat(json).extractingPath("$.theme").isEqualTo("DARK");
				assertThat(json).extractingPath("$.privacy.showCollection").isEqualTo(false);
			});

		assertThat(mvc.get().uri("/api/v1/users/{u}", user.username())).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.bio").isEqualTo("Coleccionista");
				assertThat(json).extractingPath("$.restricted").isEqualTo(false);
			});

		mvc.patch()
			.uri("/api/v1/me/profile")
			.header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"displayName\":\"Ada\",\"visibility\":\"PRIVATE\"}")
			.exchange();
		assertThat(mvc.get().uri("/api/v1/users/{u}", user.username())).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.restricted").isEqualTo(true);
				assertThat(json).extractingPath("$.bio").isNull();
			});
		assertThat(mvc.get().uri("/api/v1/users/does-not-exist")).hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void changePasswordRequiresCurrentPassword() {
		LoggedIn user = auth.registerVerifyAndLogin();
		assertThat(mvc.put()
			.uri("/api/v1/me/password")
			.header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"currentPassword\":\"nope-nope-nope\",\"newPassword\":\"new-password-1234\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(mvc.put()
			.uri("/api/v1/me/password")
			.header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"currentPassword\":\"%s\",\"newPassword\":\"new-password-1234\"}"
				.formatted(AuthTestSupport.PASSWORD))).hasStatusOk();
		assertThat(refresh(user.refreshCookie())).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(auth.login(user.email(), "new-password-1234")).hasStatusOk();
	}

	@Test
	void exportAndDeleteAccount() {
		LoggedIn user = auth.registerVerifyAndLogin();
		assertThat(mvc.post().uri("/api/v1/me/export").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.hasStatusOk()
			.hasHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"hobbycenter-export.json\"")
			.bodyJson()
			.extractingPath("$.account.username")
			.isEqualTo(user.username());

		assertThat(mvc.delete()
			.uri("/api/v1/me")
			.header(HttpHeaders.AUTHORIZATION, user.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"password\":\"%s\"}".formatted(AuthTestSupport.PASSWORD))).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(auth.login(user.email(), AuthTestSupport.PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.hasStatus(HttpStatus.UNAUTHORIZED);
		// El email queda libre para una cuenta nueva
		assertThat(auth.register(AuthTestSupport.uniqueUsername(), user.email())).hasStatus(HttpStatus.CREATED);
	}

	private MvcTestResult refresh(Cookie cookie) {
		return mvc.post().uri("/api/v1/auth/refresh").cookie(cookie).exchange();
	}

}
