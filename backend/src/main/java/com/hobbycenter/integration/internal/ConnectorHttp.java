package com.hobbycenter.integration.internal;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hobbycenter.integration.internal.CatalogConnector.ConnectorException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * HTTP común de los conectores de la Fase 13: peticiones JSON espaciadas según el límite
 * de cada proveedor, reintentos ante 429 y errores 5xx, errores traducidos a
 * {@link ConnectorException} y descarga de imágenes solo desde el CDN del proveedor.
 */
final class ConnectorHttp {

	private static final Logger log = LoggerFactory.getLogger(ConnectorHttp.class);

	/** Intentos por petición (los 429, los 5xx y las conexiones cortadas se reintentan). */
	private static final int ATTEMPTS = 4;

	private static final Pattern TAGS = Pattern.compile("<[^>]*>");

	private final String name;

	private final IntegrationProperties.Provider props;

	private final String userAgent;

	private final JsonMapper json;

	private final Clock clock;

	private final HttpClient http;

	private Instant lastRequest = Instant.EPOCH;

	ConnectorHttp(String name, IntegrationProperties.Provider props, String userAgent, JsonMapper json, Clock clock) {
		this.name = name;
		this.props = props;
		this.userAgent = userAgent;
		this.json = json;
		this.clock = clock;
		this.http = HttpClient.newBuilder()
			.connectTimeout(props.timeout())
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();
	}

	String api() {
		return props.apiUrl();
	}

	/** Primer CDN de imágenes del proveedor ({@code image-url} admite varios separados por comas). */
	String images() {
		return props.imageUrl().split(",")[0].strip();
	}

	/** GET a {@code api() + path}; null si responde 404. */
	JsonNode get(String path, Map<String, String> headers) {
		return send("GET", path, null, headers, false);
	}

	/** Como {@link #get}, pero un 400 también es «sin resultados» (YGOPRODeck responde así). */
	JsonNode getOrEmpty(String path, Map<String, String> headers) {
		return send("GET", path, null, headers, true);
	}

	/** POST con cuerpo JSON. */
	JsonNode post(String path, Object body, Map<String, String> headers) {
		return send("POST", path, json.writeValueAsString(body), headers, false);
	}

	private JsonNode send(String method, String path, String body, Map<String, String> headers,
			boolean badRequestIsEmpty) {
		for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
			HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(props.apiUrl() + path))
				.timeout(props.timeout())
				.header("User-Agent", userAgent)
				.header("Accept", "application/json");
			headers.forEach(builder::header);
			if (body == null) {
				builder.GET();
			}
			else {
				builder.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body));
			}
			pace();
			HttpResponse<String> response;
			try {
				response = exchange(builder.build(), HttpResponse.BodyHandlers.ofString());
			}
			catch (ConnectorException ex) {
				// Conexión cortada o sin respuesta a tiempo: también es un fallo pasajero
				if (attempt < ATTEMPTS - 1 && ex.getCause() instanceof IOException) {
					sleep(Duration.ofSeconds(attempt + 1L));
					continue;
				}
				throw ex;
			}
			int status = response.statusCode();
			if (status == 200) {
				return json.readTree(response.body());
			}
			if (status == 404 || (status == 400 && badRequestIsEmpty)) {
				return null;
			}
			// Límite de peticiones o fallo pasajero del proveedor: se reintenta con espera creciente
			if ((status == 429 || status >= 500) && attempt < ATTEMPTS - 1) {
				sleep(Duration.ofSeconds(attempt + 1L));
				continue;
			}
			log.warn("{} {} failed with {}: {}", name, path, status, abbreviate(response.body()));
			throw new ConnectorException(name + " responded " + status + ": " + abbreviate(response.body()),
					status == 401 || status == 403);
		}
		throw new ConnectorException(name + " is rate limiting the requests", false);
	}

	byte[] download(String url) {
		if (url == null || java.util.Arrays.stream(props.imageUrl().split(",")).map(String::strip)
			.filter(p -> !p.isEmpty())
			.noneMatch(url::startsWith)) {
			throw new ConnectorException("Image URL outside the " + name + " CDN: " + url, false);
		}
		HttpRequest request = HttpRequest.newBuilder(URI.create(url))
			.timeout(props.timeout())
			.header("User-Agent", userAgent)
			.GET()
			.build();
		HttpResponse<byte[]> response = exchange(request, HttpResponse.BodyHandlers.ofByteArray());
		if (response.statusCode() != 200) {
			throw new ConnectorException("Image download failed (" + response.statusCode() + "): " + url, false);
		}
		return response.body();
	}

	private synchronized void pace() {
		Instant next = lastRequest.plus(props.minInterval());
		Instant now = clock.instant();
		if (next.isAfter(now)) {
			sleep(Duration.between(now, next));
		}
		lastRequest = clock.instant();
	}

	private <T> HttpResponse<T> exchange(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
		try {
			return http.send(request, handler);
		}
		catch (IOException ex) {
			throw new ConnectorException("Connection to " + request.uri().getHost() + " failed: " + ex.getMessage(), ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new ConnectorException("Interrupted", ex);
		}
	}

	private static void sleep(Duration d) {
		try {
			Thread.sleep(d);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new ConnectorException("Interrupted", ex);
		}
	}

	// --- Utilidades de los conectores ----------------------------------------------------------

	static String encode(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}

	/** Texto de un nodo escalar; vacío si falta, es null o es un objeto. */
	static String text(JsonNode n) {
		return n == null || n.isMissingNode() || n.isNull() || !n.isValueNode() ? "" : n.asString();
	}

	static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

	/** Texto sin HTML (descripciones de AniList y Open Library). */
	static String plain(String s) {
		if (s == null || s.isBlank()) {
			return null;
		}
		String text = TAGS.matcher(s.replace("<br>", "\n").replace("<br/>", "\n").replace("<br />", "\n"))
			.replaceAll("")
			.replace("&amp;", "&")
			.replace("&quot;", "\"")
			.replace("&#039;", "'")
			.replace("&lt;", "<")
			.replace("&gt;", ">")
			.replaceAll("\n{3,}", "\n\n")
			.strip();
		return text.isEmpty() ? null : text;
	}

	/** Recorta a {@code max} caracteres. */
	static String cut(String s, int max) {
		return s == null || s.length() <= max ? s : s.substring(0, max);
	}

	/** Consulta de búsqueda saneada (sin comillas ni barras). */
	static String cleanQuery(String q) {
		return q == null ? "" : q.replaceAll("[\"\\\\;]", " ").strip();
	}

	/** Traduce valores del proveedor con la tabla {@code mapping[key]}; los que no están se ignoran. */
	@SuppressWarnings("unchecked")
	static java.util.List<String> mapValues(Iterable<String> raw, Map<String, Object> mapping, String key) {
		Map<String, Object> table = mapping.get(key) instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
		java.util.Set<String> values = new java.util.LinkedHashSet<>();
		for (String r : raw) {
			if (table.get(r) instanceof String v) {
				values.add(v);
			}
		}
		return java.util.List.copyOf(values);
	}

	static String stringOf(Object o) {
		return o instanceof String s && !s.isBlank() ? s : null;
	}

	private static String abbreviate(String s) {
		return s == null ? "" : s.length() > 300 ? s.substring(0, 300) : s;
	}

}
