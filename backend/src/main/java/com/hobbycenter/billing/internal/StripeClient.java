package com.hobbycenter.billing.internal;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.web.ApiException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cliente mínimo de la API de Stripe (formularios {@code application/x-www-form-urlencoded}
 * y respuestas JSON) y verificación de la firma de los webhooks. Sin SDK: solo se usan
 * Checkout, Customer Portal y la lectura de suscripciones.
 */
@Component
class StripeClient {

	private static final Logger log = LoggerFactory.getLogger(StripeClient.class);

	private final BillingProperties props;

	private final JsonMapper json;

	private final HttpClient http;

	StripeClient(BillingProperties props, JsonMapper json) {
		this.props = props;
		this.json = json;
		this.http = HttpClient.newBuilder().connectTimeout(props.timeout()).build();
	}

	/** POST con parámetros de formulario (se conserva el orden; claves con corchetes). */
	JsonNode post(String path, Map<String, String> form) {
		String body = form.entrySet()
			.stream()
			.map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
			.collect(Collectors.joining("&"));
		return send(HttpRequest.newBuilder(URI.create(props.apiUrl() + path))
			.header("Content-Type", "application/x-www-form-urlencoded")
			.POST(HttpRequest.BodyPublishers.ofString(body)));
	}

	JsonNode get(String path) {
		return send(HttpRequest.newBuilder(URI.create(props.apiUrl() + path)).GET());
	}

	private JsonNode send(HttpRequest.Builder builder) {
		HttpRequest request = builder.timeout(props.timeout())
			.header("Authorization", "Bearer " + props.secretKey())
			.header("Accept", "application/json")
			.build();
		HttpResponse<String> response;
		try {
			response = http.send(request, HttpResponse.BodyHandlers.ofString());
		}
		catch (IOException ex) {
			throw new ApiException(HttpStatus.BAD_GATEWAY, "billing-unavailable", "Stripe is not reachable");
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new ApiException(HttpStatus.BAD_GATEWAY, "billing-unavailable", "Interrupted");
		}
		if (response.statusCode() / 100 != 2) {
			log.warn("Stripe {} {} failed with {}: {}", request.method(), request.uri().getPath(), response.statusCode(),
					abbreviate(response.body()));
			throw new ApiException(HttpStatus.BAD_GATEWAY, "billing-unavailable",
					"Stripe responded " + response.statusCode());
		}
		return json.readTree(response.body());
	}

	/**
	 * Comprueba la cabecera {@code Stripe-Signature} ({@code t=…,v1=…}): HMAC-SHA256 de
	 * {@code t + "." + cuerpo} con el secreto del endpoint, y que la marca de tiempo no
	 * esté fuera de la tolerancia (evita reenvíos de eventos antiguos).
	 */
	boolean validSignature(String payload, String header, Instant now) {
		if (header == null || props.webhookSecret() == null || props.webhookSecret().isBlank()) {
			return false;
		}
		Long timestamp = null;
		List<String> signatures = new ArrayList<>();
		for (String part : header.split(",")) {
			String[] kv = part.trim().split("=", 2);
			if (kv.length != 2) {
				continue;
			}
			if (kv[0].equals("t")) {
				try {
					timestamp = Long.parseLong(kv[1]);
				}
				catch (NumberFormatException ex) {
					return false;
				}
			}
			else if (kv[0].equals("v1")) {
				signatures.add(kv[1]);
			}
		}
		if (timestamp == null || signatures.isEmpty()
				|| Math.abs(now.getEpochSecond() - timestamp) > props.signatureTolerance().toSeconds()) {
			return false;
		}
		byte[] expected = HexFormat.of().formatHex(hmac(timestamp + "." + payload)).getBytes(StandardCharsets.US_ASCII);
		return signatures.stream()
			.anyMatch(s -> MessageDigest.isEqual(expected, s.getBytes(StandardCharsets.US_ASCII)));
	}

	byte[] hmac(String data) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(props.webhookSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
		}
		catch (java.security.GeneralSecurityException ex) {
			throw new IllegalStateException(ex);
		}
	}

	JsonNode parse(String payload) {
		return json.readTree(payload);
	}

	static Map<String, String> form() {
		return new LinkedHashMap<>();
	}

	private static String encode(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}

	private static String abbreviate(String s) {
		return s == null ? "" : s.length() > 300 ? s.substring(0, 300) : s;
	}

}
