package com.hobbycenter.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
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
import com.hobbycenter.shared.mail.EmailSender.EmailMessage;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;

/**
 * Fase 9 (notificaciones externas): entregas por email con preferencias por canal,
 * Web Push cifrado (RFC 8291) con VAPID contra un servicio push falso, reintentos y
 * suscripciones caducadas, y resumen por email.
 */
@IntegrationTest
class ExternalNotificationsTests {

	static HttpServer pushService;

	static final List<byte[]> pushBodies = new CopyOnWriteArrayList<>();

	static final List<String> pushAuth = new CopyOnWriteArrayList<>();

	/** Respuesta del servicio push por ruta (201 por defecto). */
	static final Map<String, Integer> pushStatus = new ConcurrentHashMap<>();

	static final AtomicInteger pushCalls = new AtomicInteger();

	@BeforeAll
	static void startPushService() throws IOException {
		pushService = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		pushService.createContext("/push/", ex -> {
			pushCalls.incrementAndGet();
			pushBodies.add(ex.getRequestBody().readAllBytes());
			pushAuth.add(ex.getRequestHeaders().getFirst("Authorization"));
			int status = pushStatus.getOrDefault(ex.getRequestURI().getPath(), 201);
			ex.sendResponseHeaders(status, -1);
			ex.close();
		});
		pushService.start();
	}

	@AfterAll
	static void stopPushService() {
		pushService.stop(0);
	}

	static String endpoint(String name) {
		return "http://127.0.0.1:" + pushService.getAddress().getPort() + "/push/" + name;
	}

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ApplicationContext context;

	@Test
	void emailPushRetriesAndDigest() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String anaId = JsonPath.read(body(ana, "/api/v1/me"), "$.id");

		// Preferencias por canal con sus valores por defecto
		String prefs = body(ana, "/api/v1/me/notification-preferences");
		assertThat(JsonPath.<List<Boolean>>read(prefs, "$[?(@.type == 'MENTION')].email")).containsExactly(true);
		assertThat(JsonPath.<List<Boolean>>read(prefs, "$[?(@.type == 'NEW_FOLLOWER')].email")).containsExactly(false);
		assertThat(JsonPath.<List<Boolean>>read(prefs, "$[?(@.type == 'NEW_FOLLOWER')].push")).containsExactly(true);
		assertThat(send(null, "GET", "/api/v1/notifications/push-config", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.enabled").isEqualTo(true);
			assertThat(json).extractingPath("$.publicKey").asString().isNotBlank();
		});

		// Suscripción Web Push de ana (el registro por la API exige https: se guarda una de prueba directamente)
		assertThat(send(ana, "POST", "/api/v1/me/devices", "{\"endpoint\":\"http://inseguro\",\"keys\":{\"p256dh\":\"x\",\"auth\":\"y\"}}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		KeyPair browser = p256();
		byte[] authSecret = new byte[16];
		new java.security.SecureRandom().nextBytes(authSecret);
		String p256dh = b64(encode((ECPublicKey) browser.getPublic()));
		jdbc.sql("INSERT INTO device_tokens (id, user_id, platform, token, keys) VALUES (gen_random_uuid(), CAST(:u AS uuid), 'WEB', :t, CAST(:k AS jsonb))")
			.param("u", anaId)
			.param("t", endpoint("ana-ok"))
			.param("k", "{\"p256dh\":\"%s\",\"auth\":\"%s\"}".formatted(p256dh, b64(authSecret)))
			.update();
		jdbc.sql("INSERT INTO device_tokens (id, user_id, platform, token, keys) VALUES (gen_random_uuid(), CAST(:u AS uuid), 'WEB', :t, CAST(:k AS jsonb))")
			.param("u", anaId)
			.param("t", endpoint("ana-gone"))
			.param("k", "{\"p256dh\":\"%s\",\"auth\":\"%s\"}".formatted(p256dh, b64(authSecret)))
			.update();
		pushStatus.put("/push/ana-gone", 410);

		// bob sigue a ana: notificación con push (sin email por defecto)
		assertThat(send(bob, "PUT", "/api/v1/me/following/" + ana.username(), null)).hasStatus(HttpStatus.NO_CONTENT);
		await(() -> count("SELECT count(*) FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid)", anaId) == 1);
		dispatch();
		assertThat(status("WEB_PUSH", anaId)).isEqualTo("SENT");
		assertThat(count("SELECT count(*) FROM device_tokens WHERE user_id = CAST(:u AS uuid)", anaId)).isEqualTo(1);
		// El mensaje llega cifrado y con VAPID válido
		byte[] plain = decrypt(pushBodies.getFirst(), browser, authSecret);
		String payload = new String(plain, StandardCharsets.UTF_8);
		assertThat(payload).contains("empezó a seguirte").contains("/u/" + bob.username());
		String vapid = pushAuth.getFirst();
		assertThat(vapid).startsWith("vapid t=").contains(", k=");
		assertThat(verifyVapid(vapid)).isTrue();

		// Mención: email además del push
		jdbc.sql("DELETE FROM device_tokens WHERE user_id = CAST(:u AS uuid)").param("u", anaId).update();
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + game(auth), "{\"inCollection\":true}")).hasStatusOk();
		String activity = awaitActivity(ana);
		mail.sent().clear();
		assertThat(send(bob, "POST", "/api/v1/activities/" + activity + "/comments", "{\"body\":\"Hola @" + ana.username() + "\"}"))
			.hasStatus(HttpStatus.CREATED);
		await(() -> count("SELECT count(*) FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid) AND channel = 'EMAIL'", anaId) == 1);
		dispatch();
		assertThat(status("EMAIL", anaId)).isEqualTo("SENT");
		EmailMessage email = mail.sent().stream().filter(m -> m.to().equals(ana.email())).findFirst().orElseThrow();
		assertThat(email.subject()).contains("te mencionó");
		assertThat(email.htmlBody()).contains("/activity/" + activity).contains("/settings/notifications");

		// Baja en un clic desde el email (RFC 8058): cabeceras y enlace con token firmado
		assertThat(email.headers()).containsEntry("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
		String header = email.headers().get("List-Unsubscribe");
		String token = header.substring(header.indexOf("token=") + 6, header.length() - 1);
		assertThat(email.htmlBody()).contains("/unsubscribe?token=" + token);
		assertThat(send(null, "POST", "/api/v1/notifications/unsubscribe?token=" + token.substring(0, token.length() - 2) + "xx", null))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(null, "GET", "/api/v1/notifications/unsubscribe?token=" + token, null)).bodyJson()
			.extractingPath("$.scope")
			.isEqualTo("MENTION");
		assertThat(send(null, "POST", "/api/v1/notifications/unsubscribe?token=" + token, null)).hasStatusOk();
		assertThat(JsonPath.<List<Boolean>>read(body(ana, "/api/v1/me/notification-preferences"), "$[?(@.type == 'MENTION')].email"))
			.containsExactly(false);
		assertThat(send(bob, "POST", "/api/v1/activities/" + activity + "/comments", "{\"body\":\"Otra @" + ana.username() + "\"}"))
			.hasStatus(HttpStatus.CREATED);
		await(() -> count("SELECT count(*) FROM notifications WHERE recipient_id = CAST(:u AS uuid) AND type = 'MENTION'", anaId) == 2);
		assertThat(count("SELECT count(*) FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid) AND channel = 'EMAIL'", anaId))
			.isEqualTo(1);

		// Reintentos: el servicio push falla con 500, la entrega queda pendiente con espera
		String bobId = JsonPath.read(body(bob, "/api/v1/me"), "$.id");
		jdbc.sql("INSERT INTO device_tokens (id, user_id, platform, token, keys) VALUES (gen_random_uuid(), CAST(:u AS uuid), 'WEB', :t, CAST(:k AS jsonb))")
			.param("u", bobId)
			.param("t", endpoint("bob-down"))
			.param("k", "{\"p256dh\":\"%s\",\"auth\":\"%s\"}".formatted(p256dh, b64(authSecret)))
			.update();
		pushStatus.put("/push/bob-down", 500);
		assertThat(send(ana, "PUT", "/api/v1/me/following/" + bob.username(), null)).hasStatus(HttpStatus.NO_CONTENT);
		await(() -> count("SELECT count(*) FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid)", bobId) == 1);
		dispatch();
		// La tarea programada puede haberla cogido antes: se espera a que acabe el envío
		await(() -> count("SELECT attempts FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid)", bobId) == 1);
		Map<String, Object> retry = jdbc.sql("SELECT status, attempts, last_error, next_attempt_at > now() AS later FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid)")
			.param("u", bobId)
			.query()
			.singleRow();
		assertThat(retry.get("status")).isEqualTo("PENDING");
		assertThat(retry.get("attempts")).isEqualTo(1);
		assertThat(retry.get("later")).isEqualTo(true);
		assertThat((String) retry.get("last_error")).contains("500");

		// Resumen diario: las notificaciones sin leer de ana en un email
		assertThat(send(ana, "PUT", "/api/v1/me/notification-settings", "{\"digest\":\"DAILY\"}")).hasStatusOk();
		assertThat(send(ana, "PUT", "/api/v1/me/notification-settings", "{\"digest\":\"HOURLY\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		mail.sent().clear();
		invoke("digestJob", "sendDue");
		EmailMessage digest = mail.sent().stream().filter(m -> m.to().equals(ana.email())).findFirst().orElseThrow();
		assertThat(digest.subject()).contains("notificaciones sin leer");
		assertThat(digest.htmlBody()).contains("empezó a seguirte").contains("te mencionó");
		assertThat(digest.headers()).containsKey("List-Unsubscribe");
		// Sin novedades no se repite
		mail.sent().clear();
		invoke("digestJob", "sendDue");
		assertThat(mail.sent().stream().filter(m -> m.to().equals(ana.email()))).isEmpty();
		// La baja del resumen lo desactiva
		String digestHeader = digest.headers().get("List-Unsubscribe");
		String digestToken = digestHeader.substring(digestHeader.indexOf("token=") + 6, digestHeader.length() - 1);
		assertThat(send(null, "POST", "/api/v1/notifications/unsubscribe?token=" + digestToken, null)).bodyJson()
			.extractingPath("$.scope")
			.isEqualTo("DIGEST");
		assertThat(send(ana, "GET", "/api/v1/me/notification-settings", null)).bodyJson()
			.extractingPath("$.digest")
			.isEqualTo("NONE");

		// Administración: canales, plantillas y estadísticas
		LoggedIn admin = auth.admin(jdbc);
		assertThat(send(admin, "GET", "/api/v1/admin/notification-channels", null)).bodyJson()
			.extractingPath("$[?(@.code == 'WEB_PUSH')].configured")
			.asArray()
			.containsExactly(true);
		assertThat(send(admin, "PUT", "/api/v1/admin/notification-channels/IN_APP", "{\"enabled\":false}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(ana, "GET", "/api/v1/admin/notification-channels", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "GET", "/api/v1/admin/notification-stats", null)).bodyJson()
			.extractingPath("$[?(@.channel == 'EMAIL' && @.status == 'SENT')].count")
			.asArray()
			.isNotEmpty();
		String original = AuthTestSupport.contentOf(send(admin, "GET", "/api/v1/admin/notification-templates", null).getResponse());
		assertThat(JsonPath.<List<String>>read(original, "$[?(@.code == 'MENTION')].title.es")).containsExactly("{actor} te mencionó en un comentario");
		assertThat(send(admin, "PUT", "/api/v1/admin/notification-templates/MENTION", "{\"title\":{\"en\":\"x\"},\"body\":{\"es\":\"y\"}}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, "PUT", "/api/v1/admin/notification-templates/MENTION",
				"{\"title\":{\"es\":\"¡{actor} te ha nombrado!\",\"en\":\"{actor} named you!\"},\"body\":{\"es\":\"Entra a verlo.\"}}"))
			.hasStatusOk();
		// El canal EMAIL apagado globalmente no crea entregas; el texto nuevo se usa al volver a encenderlo
		assertThat(send(admin, "PUT", "/api/v1/admin/notification-channels/EMAIL", "{\"enabled\":false}")).hasStatusOk();
		assertThat(send(ana, "PUT", "/api/v1/me/notification-preferences", "[{\"type\":\"MENTION\",\"inApp\":true,\"email\":true}]"))
			.hasStatusOk();
		long emailsBefore = count("SELECT count(*) FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid) AND channel = 'EMAIL'", anaId);
		assertThat(send(bob, "POST", "/api/v1/activities/" + activity + "/comments", "{\"body\":\"Sin email @" + ana.username() + "\"}"))
			.hasStatus(HttpStatus.CREATED);
		await(() -> count("SELECT count(*) FROM notifications WHERE recipient_id = CAST(:u AS uuid) AND type = 'MENTION'", anaId) == 3);
		assertThat(count("SELECT count(*) FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid) AND channel = 'EMAIL'", anaId))
			.isEqualTo(emailsBefore);
		assertThat(send(admin, "PUT", "/api/v1/admin/notification-channels/EMAIL", "{\"enabled\":true}")).hasStatusOk();
		mail.sent().clear();
		assertThat(send(bob, "POST", "/api/v1/activities/" + activity + "/comments", "{\"body\":\"Con email @" + ana.username() + "\"}"))
			.hasStatus(HttpStatus.CREATED);
		await(() -> count("SELECT count(*) FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid) AND channel = 'EMAIL'", anaId) == emailsBefore + 1);
		dispatch();
		assertThat(mail.sent().stream().filter(m -> m.to().equals(ana.email())).map(EmailMessage::subject))
			.contains("¡" + bob.username() + " te ha nombrado!");
		// Se deja el texto como estaba (otros tests lo esperan)
		assertThat(send(admin, "PUT", "/api/v1/admin/notification-templates/MENTION",
				"{\"title\":{\"es\":\"{actor} te mencionó en un comentario\",\"en\":\"{actor} mentioned you in a comment\"},"
						+ "\"body\":{\"es\":\"Abre HobbyCenter para leerlo.\",\"en\":\"Open HobbyCenter to read it.\"}}"))
			.hasStatusOk();
	}

	// --- Ayudas ----------------------------------------------------------------------------

	private String game(AuthTestSupport auth) {
		LoggedIn admin = auth.admin(jdbc);
		return JsonPath.read(AuthTestSupport.contentOf(send(admin, "POST", "/api/v1/admin/items",
				"{\"hobby\":\"gaming\",\"type\":\"GAME\",\"title\":\"Tunic %s\",\"attributes\":{}}".formatted(System.nanoTime()))
			.getResponse()), "$.id");
	}

	private String awaitActivity(LoggedIn who) throws InterruptedException {
		String[] id = new String[1];
		await(() -> {
			List<String> ids = JsonPath.read(body(who, "/api/v1/me/feed"), "$.content[?(@.verb == 'ADDED_TO_COLLECTION')].id");
			id[0] = ids.isEmpty() ? null : ids.getFirst();
			return id[0] != null;
		});
		return id[0];
	}

	private void dispatch() {
		invoke("deliveryDispatcher", "dispatchPending");
	}

	private void invoke(String bean, String method) {
		Object target = context.getBean(bean);
		try {
			var m = target.getClass().getMethod(method);
			m.setAccessible(true);
			m.invoke(target);
		}
		catch (ReflectiveOperationException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private String status(String channel, String userId) {
		return jdbc.sql("SELECT status FROM notification_deliveries WHERE recipient_id = CAST(:u AS uuid) AND channel = :c ORDER BY created_at DESC LIMIT 1")
			.param("u", userId)
			.param("c", channel)
			.query(String.class)
			.single();
	}

	private long count(String sql, String userId) {
		return jdbc.sql(sql).param("u", userId).query(Long.class).single();
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (!condition.getAsBoolean()) {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met in time");
			}
			Thread.sleep(100);
		}
	}

	private String body(LoggedIn who, String uri) {
		return AuthTestSupport.contentOf(send(who, "GET", uri, null).getResponse());
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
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

	// --- Lado del navegador: descifrado RFC 8291 y verificación VAPID ---------------------

	static KeyPair p256() throws Exception {
		KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
		g.initialize(new ECGenParameterSpec("secp256r1"));
		return g.generateKeyPair();
	}

	static byte[] decrypt(byte[] body, KeyPair browser, byte[] authSecret) throws Exception {
		ByteBuffer buf = ByteBuffer.wrap(body);
		byte[] salt = new byte[16];
		buf.get(salt);
		buf.getInt();
		byte[] asPublic = new byte[buf.get()];
		buf.get(asPublic);
		byte[] ciphertext = new byte[buf.remaining()];
		buf.get(ciphertext);
		KeyAgreement ka = KeyAgreement.getInstance("ECDH");
		ka.init(browser.getPrivate());
		ka.doPhase(decodePublic(asPublic), true);
		byte[] ecdh = ka.generateSecret();
		byte[] uaPublic = encode((ECPublicKey) browser.getPublic());
		byte[] ikm = hkdf(authSecret, ecdh, concat("WebPush: info".getBytes(StandardCharsets.US_ASCII), new byte[] { 0 }, uaPublic, asPublic), 32);
		byte[] cek = hkdf(salt, ikm, concat("Content-Encoding: aes128gcm".getBytes(StandardCharsets.US_ASCII), new byte[] { 0 }), 16);
		byte[] nonce = hkdf(salt, ikm, concat("Content-Encoding: nonce".getBytes(StandardCharsets.US_ASCII), new byte[] { 0 }), 12);
		Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
		c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
		byte[] padded = c.doFinal(ciphertext);
		assertThat(padded[padded.length - 1]).isEqualTo((byte) 2);
		return Arrays.copyOf(padded, padded.length - 1);
	}

	/** Comprueba la firma ES256 del JWT con la clave pública que acompaña al header. */
	static boolean verifyVapid(String header) throws Exception {
		String jwt = header.substring("vapid t=".length(), header.indexOf(','));
		String key = header.substring(header.indexOf("k=") + 2).trim();
		String[] parts = jwt.split("\\.");
		Signature s = Signature.getInstance("SHA256withECDSAinP1363Format");
		s.initVerify(decodePublic(Base64.getUrlDecoder().decode(key)));
		s.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
		String claims = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
		return s.verify(Base64.getUrlDecoder().decode(parts[2])) && claims.contains("\"aud\":\"http://127.0.0.1:");
	}

	static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(salt, "HmacSHA256"));
		byte[] prk = mac.doFinal(ikm);
		mac.init(new SecretKeySpec(prk, "HmacSHA256"));
		return Arrays.copyOf(mac.doFinal(concat(info, new byte[] { 1 })), length);
	}

	static PublicKey decodePublic(byte[] p) throws Exception {
		AlgorithmParameters params = AlgorithmParameters.getInstance("EC");
		params.init(new ECGenParameterSpec("secp256r1"));
		ECParameterSpec spec = params.getParameterSpec(ECParameterSpec.class);
		return KeyFactory.getInstance("EC")
			.generatePublic(new ECPublicKeySpec(new ECPoint(new BigInteger(1, Arrays.copyOfRange(p, 1, 33)),
					new BigInteger(1, Arrays.copyOfRange(p, 33, 65))), spec));
	}

	static byte[] encode(ECPublicKey key) {
		byte[] out = new byte[65];
		out[0] = 4;
		System.arraycopy(fixed(key.getW().getAffineX()), 0, out, 1, 32);
		System.arraycopy(fixed(key.getW().getAffineY()), 0, out, 33, 32);
		return out;
	}

	static byte[] fixed(BigInteger v) {
		byte[] raw = v.toByteArray();
		byte[] out = new byte[32];
		int len = Math.min(raw.length, 32);
		System.arraycopy(raw, raw.length - len, out, 32 - len, len);
		return out;
	}

	static byte[] concat(byte[]... parts) {
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		for (byte[] p : parts) {
			out.writeBytes(p);
		}
		return out.toByteArray();
	}

	static String b64(byte[] b) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
	}

}
