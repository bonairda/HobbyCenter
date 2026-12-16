package com.hobbycenter.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Fase 16: avisos push a la app móvil por FCM (servidor falso de Google: token OAuth con JWT
 * RS256 firmado con la cuenta de servicio y {@code messages:send}), registro de dispositivos,
 * borrado de tokens caducados y asociación del dominio con la app (assetlinks.json).
 */
@IntegrationTest
class MobilePushTests {

	static final KeyPair KEYS;

	static final HttpServer GOOGLE;

	/** Cuerpos recibidos en messages:send. */
	static final List<String> SENT = new CopyOnWriteArrayList<>();

	static final List<String> ASSERTIONS = new CopyOnWriteArrayList<>();

	static {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			KEYS = generator.generateKeyPair();
			GOOGLE = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			GOOGLE.createContext("/token", ex -> {
				String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
				String assertion = java.net.URLDecoder.decode(body.substring(body.indexOf("assertion=") + 10), StandardCharsets.UTF_8);
				ASSERTIONS.add(assertion);
				reply(ex, verify(assertion) ? 200 : 401, "{\"access_token\":\"ya29.test\",\"expires_in\":3600}");
			});
			GOOGLE.createContext("/v1/projects/hc-test/messages:send", ex -> {
				String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
				if (!"Bearer ya29.test".equals(ex.getRequestHeaders().getFirst("Authorization"))) {
					reply(ex, 401, "{}");
					return;
				}
				SENT.add(body);
				if (body.contains("\"token\":\"dead-token\"")) {
					reply(ex, 404, "{\"error\":{\"status\":\"NOT_FOUND\",\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}");
					return;
				}
				reply(ex, 200, "{\"name\":\"projects/hc-test/messages/1\"}");
			});
			GOOGLE.start();
		}
		catch (Exception ex) {
			throw new ExceptionInInitializerError(ex);
		}
	}

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ApplicationContext context;

	@DynamicPropertySource
	static void props(DynamicPropertyRegistry registry) {
		String base = "http://127.0.0.1:" + GOOGLE.getAddress().getPort();
		// La clave en una sola línea (el lector ignora los saltos de línea del PEM)
		String pem = "-----BEGIN PRIVATE KEY-----" + Base64.getEncoder().encodeToString(KEYS.getPrivate().getEncoded())
				+ "-----END PRIVATE KEY-----";
		String account = """
				{"type":"service_account","project_id":"hc-test","client_email":"push@hc-test.iam.gserviceaccount.com",
				 "private_key":"%s","token_uri":"%s/token"}""".formatted(pem, base);
		// En Base64, como se puede pasar por variable de entorno
		registry.add("hobbycenter.notification.fcm.service-account",
				() -> Base64.getEncoder().encodeToString(account.getBytes(StandardCharsets.UTF_8)));
		registry.add("hobbycenter.notification.fcm.api-url", () -> base);
		registry.add("hobbycenter.mobile.android-cert-sha256",
				() -> "14:6D:E9:83:C5:73:06:50:D8:EE:B9:95:2F:34:FC:64:16:A0:83:42:E6:1D:BE:A8:8A:04:96:B2:3F:CF:44:E5,no-valida");
	}

	@AfterAll
	static void stop() {
		GOOGLE.stop(0);
	}

	@Test
	void pushToTheMobileAppWithFcm() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();

		// Registro del token del móvil (y uno caducado que se borrará al enviar)
		assertThat(send(ana, "POST", "/api/v1/me/devices/mobile", "{\"platform\":\"WINDOWS\",\"token\":\"x\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "POST", "/api/v1/me/devices/mobile", "{\"platform\":\"ANDROID\",\"token\":\"live-token\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "POST", "/api/v1/me/devices/mobile", "{\"platform\":\"ANDROID\",\"token\":\"dead-token\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "POST", "/api/v1/me/devices/mobile", "{\"platform\":\"ANDROID\",\"token\":\"live-token\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		String anaId = JsonPath.read(AuthTestSupport.contentOf(send(ana, "GET", "/api/v1/me", null).getResponse()), "$.id");
		assertThat(devices(anaId)).isEqualTo(2);

		// Un aviso con push activado (nuevo seguidor) genera la entrega MOBILE_PUSH
		assertThat(send(bob, "PUT", "/api/v1/me/following/" + ana.username(), null)).hasStatus(HttpStatus.NO_CONTENT);
		await(() -> jdbc.sql("SELECT count(*) FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid) AND channel = 'MOBILE_PUSH'")
			.param("u", anaId)
			.query(Long.class)
			.single() == 1);
		Object dispatcher = context.getBean("deliveryDispatcher");
		var dispatch = dispatcher.getClass().getMethod("dispatchPending");
		dispatch.setAccessible(true);
		dispatch.invoke(dispatcher);

		assertThat(jdbc.sql("SELECT status FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid) AND channel = 'MOBILE_PUSH'")
			.param("u", anaId)
			.query(String.class)
			.single()).isEqualTo("SENT");
		String live = SENT.stream().filter(b -> b.contains("live-token")).findFirst().orElseThrow();
		assertThat(JsonPath.<String>read(live, "$.message.data.path")).isEqualTo("/u/" + bob.username());
		assertThat(JsonPath.<String>read(live, "$.message.notification.title")).contains("seguirte");
		assertThat(JsonPath.<String>read(live, "$.message.android.priority")).isEqualTo("HIGH");
		// El token caducado se borra; el JWT de la cuenta de servicio es válido y lleva el scope de FCM
		assertThat(devices(anaId)).isEqualTo(1);
		String claims = new String(Base64.getUrlDecoder().decode(ASSERTIONS.getFirst().split("\\.")[1]), StandardCharsets.UTF_8);
		assertThat(claims).contains("\"iss\":\"push@hc-test.iam.gserviceaccount.com\"")
			.contains("firebase.messaging");

		// Aviso de prueba (ADR-122): directo a sus dispositivos, con el resultado
		assertThat(send(ana, "POST", "/api/v1/me/devices/test", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.devices").isEqualTo(1);
			assertThat(json).extractingPath("$.sent").isEqualTo(1);
		});
		assertThat(SENT.getLast()).contains("live-token").contains("/settings/notifications");

		// Baja del dispositivo al cerrar sesión en la app
		assertThat(send(ana, "POST", "/api/v1/me/devices/mobile/remove", "{\"platform\":\"ANDROID\",\"token\":\"live-token\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(devices(anaId)).isZero();

		// Canal configurado en administración
		LoggedIn admin = auth.admin(jdbc);
		assertThat(send(admin, "GET", "/api/v1/admin/notification-channels", null)).bodyJson()
			.extractingPath("$[?(@.code == 'MOBILE_PUSH')].configured")
			.asArray()
			.containsExactly(true);
	}

	@Test
	void assetLinksListOnlyValidFingerprints() {
		assertThat(mvc.get().uri("/.well-known/assetlinks.json")).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].target.package_name").isEqualTo("app.hobbycenter");
			assertThat(json).extractingPath("$[0].target.sha256_cert_fingerprints").asArray()
				.containsExactly("14:6D:E9:83:C5:73:06:50:D8:EE:B9:95:2F:34:FC:64:16:A0:83:42:E6:1D:BE:A8:8A:04:96:B2:3F:CF:44:E5");
			assertThat(json).extractingPath("$[0].relation[0]").isEqualTo("delegate_permission/common.handle_all_urls");
		});
	}

	private long devices(String userId) {
		return jdbc.sql("SELECT count(*) FROM device_tokens WHERE user_id = CAST(:u AS uuid) AND platform = 'ANDROID'")
			.param("u", userId)
			.query(Long.class)
			.single();
	}

	/** Firma RS256 del JWT con la clave pública de la cuenta de servicio. */
	static boolean verify(String jwt) {
		try {
			String[] parts = jwt.split("\\.");
			Signature signature = Signature.getInstance("SHA256withRSA");
			signature.initVerify((RSAPublicKey) KEYS.getPublic());
			signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
			return signature.verify(Base64.getUrlDecoder().decode(parts[2]));
		}
		catch (Exception ex) {
			return false;
		}
	}

	static void reply(HttpExchange ex, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().add("Content-Type", "application/json");
		ex.sendResponseHeaders(status, bytes.length);
		ex.getResponseBody().write(bytes);
		ex.close();
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (!condition.getAsBoolean()) {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met in time");
			}
			Thread.sleep(150);
		}
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			default -> mvc.get().uri(uri);
		};
		if (who != null) {
			request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		}
		request.header(HttpHeaders.ACCEPT_LANGUAGE, "es");
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
