package com.hobbycenter.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.identity.domain.Totp;
import com.jayway.jsonpath.JsonPath;

import jakarta.servlet.http.Cookie;

/**
 * Verificación en dos pasos (ADR-093): activarla, entrar con un código o uno de recuperación,
 * sesiones propias, historial y aviso de dispositivo nuevo.
 */
@IntegrationTest
class MfaFlowTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	AuthTestSupport auth;

	LoggedIn ana;

	@BeforeEach
	void setUp() {
		auth = new AuthTestSupport(mvc, mail);
		ana = auth.registerVerifyAndLogin();
	}

	@Test
	void enableSignInWithCodeAndRecoveryCode() {
		assertThat(send(ana.accessToken(), "GET", "/api/v1/me/security/mfa", null)).bodyJson()
			.extractingPath("$.enabled")
			.isEqualTo(false);
		String secret = JsonPath.read(body(send(ana.accessToken(), "POST", "/api/v1/me/security/mfa/setup", null)),
				"$.secret");
		long step = Totp.step(Instant.now().getEpochSecond());
		assertThat(send(ana.accessToken(), "POST", "/api/v1/me/security/mfa/confirm", "{\"code\":\"000000\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		List<String> codes = JsonPath.read(body(send(ana.accessToken(), "POST", "/api/v1/me/security/mfa/confirm",
				"{\"code\":\"%s\"}".formatted(Totp.code(secret, step)))), "$.codes");
		assertThat(codes).hasSize(10);

		// Con la verificación activada, la contraseña sola no abre sesión
		MvcTestResult login = auth.login(ana.email(), AuthTestSupport.PASSWORD);
		assertThat(login).hasStatus(HttpStatus.UNAUTHORIZED).bodyJson().extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/mfa-step");
		String challenge = JsonPath.read(body(login), "$.mfaToken");
		// El mismo código no vale dos veces
		assertThat(mfa(challenge, Totp.code(secret, step))).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		MvcTestResult passed = mfa(challenge, Totp.code(secret, step + 1));
		assertThat(passed).hasStatusOk();
		String token = JsonPath.read(body(passed), "$.accessToken");
		assertThat(send(token, "GET", "/api/v1/me/security/mfa", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.enabled").isEqualTo(true);
			assertThat(json).extractingPath("$.sessionVerified").isEqualTo(true);
			assertThat(json).extractingPath("$.recoveryCodesLeft").isEqualTo(10);
		});
		// El reto ya se usó
		assertThat(mfa(challenge, Totp.code(secret, step + 2))).hasStatus(HttpStatus.UNAUTHORIZED);

		// Con un código de recuperación (una sola vez)
		String second = JsonPath.read(body(auth.login(ana.email(), AuthTestSupport.PASSWORD)), "$.mfaToken");
		assertThat(mfa(second, codes.get(0).toUpperCase())).hasStatusOk();
		String third = JsonPath.read(body(auth.login(ana.email(), AuthTestSupport.PASSWORD)), "$.mfaToken");
		assertThat(mfa(third, codes.get(0))).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

		// Historial
		assertThat(send(token, "GET", "/api/v1/me/security/events", null)).bodyJson()
			.extractingPath("$.content[*].type")
			.asArray()
			.contains("MFA_ENABLED", "RECOVERY_CODE_USED");

		// Desactivar pide contraseña y código
		assertThat(send(token, "POST", "/api/v1/me/security/mfa/disable",
				"{\"password\":\"wrong-password\",\"code\":\"%s\"}".formatted(Totp.code(secret, step + 2))))
			.hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(send(token, "POST", "/api/v1/me/security/mfa/disable",
				"{\"password\":\"%s\",\"code\":\"%s\"}".formatted(AuthTestSupport.PASSWORD, codes.get(1))))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(auth.login(ana.email(), AuthTestSupport.PASSWORD)).hasStatusOk();
	}

	/** Un dispositivo recordado no pide el código; otro, sí, y cambiar o quitar lo que lo protege lo olvida (ADR-258). */
	@Test
	void rememberedDeviceSkipsTheCode() {
		String secret = JsonPath.read(body(send(ana.accessToken(), "POST", "/api/v1/me/security/mfa/setup", null)),
				"$.secret");
		long step = Totp.step(Instant.now().getEpochSecond());
		List<String> codes = JsonPath.read(body(send(ana.accessToken(), "POST", "/api/v1/me/security/mfa/confirm",
				"{\"code\":\"%s\"}".formatted(Totp.code(secret, step)))), "$.codes");

		// Sin marcar la casilla no se recuerda nada
		MvcTestResult plain = mfa(challenge(null), codes.get(0));
		assertThat(plain).hasStatusOk();
		assertThat(plain.getResponse().getCookie("hc_trust")).isNull();

		MvcTestResult remembered = remember(challenge(null), codes.get(1));
		Cookie trust = remembered.getResponse().getCookie("hc_trust");
		assertThat(trust).isNotNull();
		assertThat(trust.isHttpOnly()).isTrue();
		assertThat(trust.getMaxAge()).isEqualTo(30 * 24 * 3600);

		// El mismo dispositivo entra con la contraseña, y la sesión cuenta como verificada
		MvcTestResult again = loginWithDevice(trust);
		assertThat(again).hasStatusOk();
		String token = JsonPath.read(body(again), "$.accessToken");
		assertThat(send(token, "GET", "/api/v1/me/security/mfa", null)).bodyJson()
			.extractingPath("$.sessionVerified")
			.isEqualTo(true);
		assertThat(send(token, "GET", "/api/v1/me/security/trusted-devices", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(1);
		// La vuelta de Google pregunta con el reto
		assertThat(trusted(challenge(null), trust)).hasStatusOk();
		String pending = challenge(null);
		assertThat(trusted(pending, null)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(mfa(pending, codes.get(2))).hasStatusOk();
		// Otro dispositivo, o un secreto inventado, sigue pidiendo el código
		assertThat(loginWithDevice(null)).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(loginWithDevice(new Cookie("hc_trust", "inventado"))).hasStatus(HttpStatus.UNAUTHORIZED);
		// No vale para la cuenta de otra persona, que sí puede recordarse en el mismo navegador
		LoggedIn first = ana;
		ana = auth.registerVerifyAndLogin();
		String otherSecret = JsonPath
			.read(body(send(ana.accessToken(), "POST", "/api/v1/me/security/mfa/setup", null)), "$.secret");
		List<String> otherCodes = JsonPath.read(body(send(ana.accessToken(), "POST", "/api/v1/me/security/mfa/confirm",
				"{\"code\":\"%s\"}".formatted(Totp.code(otherSecret, step)))), "$.codes");
		assertThat(loginWithDevice(trust)).hasStatus(HttpStatus.UNAUTHORIZED);
		Cookie shared = remember(challenge(null), otherCodes.get(0), trust).getResponse().getCookie("hc_trust");
		assertThat(loginWithDevice(shared)).hasStatusOk();
		ana = first;
		assertThat(loginWithDevice(shared)).hasStatusOk();
		assertThat(loginWithDevice(trust)).hasStatus(HttpStatus.UNAUTHORIZED);

		// Olvidarlos, o cambiar la contraseña, vuelve a pedirlo
		assertThat(send(token, "DELETE", "/api/v1/me/security/trusted-devices", null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(loginWithDevice(shared)).hasStatus(HttpStatus.UNAUTHORIZED);
		Cookie last = remember(challenge(null), codes.get(3)).getResponse().getCookie("hc_trust");
		assertThat(loginWithDevice(last)).hasStatusOk();
		assertThat(send(token, "DELETE", "/api/v1/me/sessions", null)).hasStatusOk();
		assertThat(loginWithDevice(last)).hasStatus(HttpStatus.UNAUTHORIZED);
		last = remember(challenge(null), codes.get(4)).getResponse().getCookie("hc_trust");
		assertThat(send(token, "PUT", "/api/v1/me/password", "{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}"
			.formatted(AuthTestSupport.PASSWORD, AuthTestSupport.PASSWORD))).hasStatus2xxSuccessful();
		assertThat(loginWithDevice(last)).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	private String challenge(Cookie device) {
		return JsonPath.read(body(loginWithDevice(device)), "$.mfaToken");
	}

	private MvcTestResult remember(String challenge, String code, Cookie... cookies) {
		var request = mvc.post()
			.uri("/api/v1/auth/login/mfa")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"mfaToken\":\"%s\",\"code\":\"%s\",\"remember\":true}".formatted(challenge, code));
		return (cookies.length == 0 ? request : request.cookie(cookies)).exchange();
	}

	private MvcTestResult trusted(String challenge, Cookie trust) {
		var request = mvc.post()
			.uri("/api/v1/auth/login/mfa/trusted")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"mfaToken\":\"%s\"}".formatted(challenge));
		return (trust == null ? request : request.cookie(trust)).exchange();
	}

	/** Cada fallo cuenta: al quinto, el reto deja de valer. */
	@Test
	void challengeExpiresAfterFiveWrongCodes() {
		String secret = JsonPath.read(body(send(ana.accessToken(), "POST", "/api/v1/me/security/mfa/setup", null)),
				"$.secret");
		long step = Totp.step(Instant.now().getEpochSecond());
		send(ana.accessToken(), "POST", "/api/v1/me/security/mfa/confirm",
				"{\"code\":\"%s\"}".formatted(Totp.code(secret, step)));
		String challenge = JsonPath.read(body(auth.login(ana.email(), AuthTestSupport.PASSWORD)), "$.mfaToken");
		for (int i = 0; i < 5; i++) {
			assertThat(mfa(challenge, "123456")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		}
		assertThat(mfa(challenge, Totp.code(secret, step + 1))).hasStatus(HttpStatus.UNAUTHORIZED)
			.bodyJson()
			.extractingPath("$.type")
			.isEqualTo("https://hobbycenter.app/problems/mfa-challenge-expired");
	}

	@Test
	void ownSessionsAndNewDeviceAlert() {
		// Primer inicio de sesión con dispositivo: se apunta sin avisar
		MvcTestResult first = loginWithDevice(null);
		Cookie device = first.getResponse().getCookie("hc_device");
		assertThat(device).isNotNull();
		int before = mail.sent().size();
		MvcTestResult again = loginWithDevice(device);
		assertThat(again).hasStatusOk();
		assertThat(mail.sent()).hasSize(before);
		// En el mismo dispositivo, la de antes se cierra: no salen dos (ADR-321)
		List<Object> devices = JsonPath.read(body(send(JsonPath.read(body(again), "$.accessToken"), "GET", "/api/v1/me/sessions", null)), "$[*]");


		// Desde otro dispositivo: aviso por email, y una sesión más
		MvcTestResult other = loginWithDevice(null);
		assertThat(mail.sent().stream().filter(m -> m.to().equals(ana.email()))
			.anyMatch(m -> m.subject().contains("Nuevo inicio de sesión"))).isTrue();
		String token = JsonPath.read(body(other), "$.accessToken");

		List<Boolean> current = JsonPath.read(body(send(token, "GET", "/api/v1/me/sessions", null)), "$[*].current");
		assertThat(current).containsOnlyOnce(true).hasSize(devices.size() + 1);
		assertThat(send(token, "DELETE", "/api/v1/me/sessions", null)).bodyJson()
			.extractingPath("$.closed")
			.asNumber()
			.satisfies(n -> assertThat(n.intValue()).isEqualTo(devices.size()));
		assertThat(send(token, "GET", "/api/v1/me/sessions", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(1);
		// La sesión del primer inicio ya no renueva
		assertThat(mvc.post().uri("/api/v1/auth/refresh").cookie(AuthTestSupport.refreshCookieOf(first.getResponse())))
			.hasStatus(HttpStatus.UNAUTHORIZED);
	}

	private MvcTestResult loginWithDevice(Cookie device) {
		var request = mvc.post()
			.uri("/api/v1/auth/login")
			.contentType(MediaType.APPLICATION_JSON)
			.header(HttpHeaders.USER_AGENT, "Mozilla/5.0 (Windows NT 10.0) Chrome/130.0")
			.content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(ana.email(), AuthTestSupport.PASSWORD));
		if (device != null) {
			request = request.cookie(device);
		}
		return request.exchange();
	}

	private MvcTestResult mfa(String challenge, String code) {
		return mvc.post()
			.uri("/api/v1/auth/login/mfa")
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"mfaToken\":\"%s\",\"code\":\"%s\"}".formatted(challenge, code))
			.exchange();
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private MvcTestResult send(String token, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
