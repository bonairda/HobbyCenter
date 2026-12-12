package com.hobbycenter.notification.internal;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Envío de avisos push a la app móvil con Firebase Cloud Messaging (API HTTP v1) sin SDK
 * (ADR-058): con la cuenta de servicio de Firebase se firma un JWT (RS256) que se canjea
 * por un token OAuth de Google (cacheado hasta que caduca) y se llama a
 * {@code messages:send}. Sin cuenta de servicio configurada, el canal MOBILE_PUSH no envía.
 */
@Component
class FcmSender {

	private static final Logger log = LoggerFactory.getLogger(FcmSender.class);

	private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

	/** Resultado de un envío; {@code gone}: el token ya no es válido y hay que borrarlo. */
	record Result(boolean ok, boolean gone, int status, String body) {
	}

	/** Datos de la cuenta de servicio que se usan. */
	record ServiceAccount(String projectId, String clientEmail, PrivateKey privateKey, String tokenUri) {
	}

	private final NotificationProperties.Fcm props;

	private final JsonMapper json;

	private final Clock clock;

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	private final ServiceAccount account;

	private volatile String accessToken;

	private volatile Instant accessTokenExpiry = Instant.EPOCH;

	FcmSender(NotificationProperties props, JsonMapper json, Clock clock) {
		this.props = props.fcm();
		this.json = json;
		this.clock = clock;
		this.account = parse(this.props.serviceAccount(), json);
	}

	boolean enabled() {
		return account != null;
	}

	/**
	 * @param path ruta de la web que abre la app al pulsar el aviso
	 */
	Result send(String deviceToken, String title, String body, String path) {
		for (int attempt = 0; attempt < 2; attempt++) {
			String token = accessToken(attempt > 0);
			Map<String, Object> notification = new LinkedHashMap<>();
			notification.put("title", title);
			notification.put("body", body);
			Map<String, Object> message = new LinkedHashMap<>();
			message.put("token", deviceToken);
			message.put("notification", notification);
			message.put("data", Map.of("path", path == null ? "/notifications" : path));
			message.put("android", Map.of("priority", "HIGH", "notification", Map.of("channel_id", "default",
					"icon", "ic_stat_notification", "click_action", "OPEN_PATH")));
			HttpRequest request = HttpRequest
				.newBuilder(URI.create(props.apiUrl() + "/v1/projects/" + account.projectId() + "/messages:send"))
				.timeout(Duration.ofSeconds(15))
				.header("Authorization", "Bearer " + token)
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("message", message))))
				.build();
			HttpResponse<String> response = call(request);
			int status = response.statusCode();
			if (status == 401 && attempt == 0) {
				continue;
			}
			String responseBody = response.body() == null ? "" : response.body();
			// Token del dispositivo caducado o de otra app: se borra
			boolean gone = status == 404 || (status == 400 && responseBody.contains("registration-token-not-registered"))
					|| responseBody.contains("UNREGISTERED") || (status == 400 && responseBody.contains("INVALID_ARGUMENT")
							&& responseBody.contains("message.token"));
			return new Result(status == 200, gone, status,
					responseBody.length() > 300 ? responseBody.substring(0, 300) : responseBody);
		}
		throw new IllegalStateException("FCM rejected the credentials");
	}

	private synchronized String accessToken(boolean refresh) {
		if (!refresh && accessToken != null && clock.instant().isBefore(accessTokenExpiry)) {
			return accessToken;
		}
		Instant now = clock.instant();
		String assertion = jwt(now);
		String form = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", StandardCharsets.UTF_8)
				+ "&assertion=" + URLEncoder.encode(assertion, StandardCharsets.UTF_8);
		HttpRequest request = HttpRequest.newBuilder(URI.create(account.tokenUri()))
			.timeout(Duration.ofSeconds(15))
			.header("Content-Type", "application/x-www-form-urlencoded")
			.POST(HttpRequest.BodyPublishers.ofString(form))
			.build();
		HttpResponse<String> response = call(request);
		if (response.statusCode() != 200) {
			log.warn("FCM token request failed with {}", response.statusCode());
			throw new IllegalStateException("Google OAuth responded " + response.statusCode());
		}
		JsonNode node = json.readTree(response.body());
		accessToken = node.path("access_token").asString();
		accessTokenExpiry = now.plusSeconds(Math.max(60, node.path("expires_in").asLong(3600) - 60));
		return accessToken;
	}

	/** JWT firmado con la clave de la cuenta de servicio (RS256). */
	String jwt(Instant now) {
		Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
		String header = b64.encodeToString("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
		Map<String, Object> claims = new LinkedHashMap<>();
		claims.put("iss", account.clientEmail());
		claims.put("scope", SCOPE);
		claims.put("aud", account.tokenUri());
		claims.put("iat", now.getEpochSecond());
		claims.put("exp", now.getEpochSecond() + 3600);
		String payload = b64.encodeToString(json.writeValueAsString(claims).getBytes(StandardCharsets.UTF_8));
		try {
			Signature signature = Signature.getInstance("SHA256withRSA");
			signature.initSign(account.privateKey());
			signature.update((header + "." + payload).getBytes(StandardCharsets.US_ASCII));
			return header + "." + payload + "." + b64.encodeToString(signature.sign());
		}
		catch (java.security.GeneralSecurityException ex) {
			throw new IllegalStateException("Could not sign the FCM assertion", ex);
		}
	}

	private HttpResponse<String> call(HttpRequest request) {
		try {
			return http.send(request, HttpResponse.BodyHandlers.ofString());
		}
		catch (java.io.IOException ex) {
			throw new IllegalStateException("FCM connection failed: " + ex.getClass().getSimpleName());
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted");
		}
	}

	/**
	 * Cuenta de servicio en JSON (tal cual la descarga Firebase) o en Base64. Null si no hay
	 * o no es válida (se avisa en el log y el canal no envía).
	 */
	static ServiceAccount parse(String value, JsonMapper json) {
		if (value == null || value.isBlank()) {
			return null;
		}
		try {
			String text = value.strip().startsWith("{") ? value.strip()
					: new String(Base64.getDecoder().decode(value.strip()), StandardCharsets.UTF_8);
			JsonNode node = json.readTree(text);
			String pem = node.path("private_key").asString()
				.replace("-----BEGIN PRIVATE KEY-----", "")
				.replace("-----END PRIVATE KEY-----", "")
				.replaceAll("\\s", "");
			PrivateKey key = KeyFactory.getInstance("RSA")
				.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem)));
			String tokenUri = node.path("token_uri").asString("");
			return new ServiceAccount(node.path("project_id").asString(), node.path("client_email").asString(), key,
					tokenUri.isBlank() ? "https://oauth2.googleapis.com/token" : tokenUri);
		}
		catch (Exception ex) {
			log.warn("Invalid FCM service account, mobile push disabled: {}", ex.getMessage());
			return null;
		}
	}

}
