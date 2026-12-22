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
import java.util.Collection;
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

	/** Intentos por petición ante los 5xx y las conexiones cortadas. */
	private static final int ATTEMPTS = 4;

	/** Espera máxima por el límite de peticiones cuando hay alguien delante de la pantalla. */
	private static final Duration MAX_WAIT = Duration.ofSeconds(65);

	/** Y en una importación en segundo plano. */
	private static final Duration MAX_JOB_WAIT = Duration.ofMinutes(30);

	private static final Duration WAIT_STEP = Duration.ofSeconds(10);

	private static final ThreadLocal<Patience> PATIENCE = new ThreadLocal<>();

	private static final Pattern TAGS = Pattern.compile("<[^>]*>");

	private final String name;

	private final IntegrationProperties.Provider props;

	private final String userAgent;

	private final JsonMapper json;

	private final Clock clock;

	private final HttpClient http;

	private Instant lastRequest = Instant.EPOCH;

	private boolean minuteLimit;

	private boolean busyIsLimit;

	/** Separación entre peticiones según el límite que anuncia el proveedor. */
	private volatile Duration learned = Duration.ZERO;

	ConnectorHttp(String name, IntegrationProperties.Provider props, String userAgent, JsonMapper json, Clock clock) {
		this(name, props, userAgent, json, clock, HttpClient.Redirect.NORMAL);
	}

	/** Con {@code NEVER}, una dirección que configura alguien no puede llevar a otra sin comprobar (ADR-207). */
	ConnectorHttp(String name, IntegrationProperties.Provider props, String userAgent, JsonMapper json, Clock clock,
			HttpClient.Redirect redirects) {
		this.name = name;
		this.props = props;
		this.userAgent = userAgent;
		this.json = json;
		this.clock = clock;
		this.http = HttpClient.newBuilder()
			.connectTimeout(props.timeout())
			.followRedirects(redirects)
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

	/** Como {@link #get}, pero el cuerpo tal cual (los canales RSS). */
	String getText(String path, Map<String, String> headers) {
		return sendText("GET", path, null, headers, false, "application/rss+xml, application/xml, text/xml");
	}

	private JsonNode send(String method, String path, String body, Map<String, String> headers,
			boolean badRequestIsEmpty) {
		String text = sendText(method, path, body, headers, badRequestIsEmpty, "application/json");
		return text == null ? null : json.readTree(text);
	}

	private String sendText(String method, String path, String body, Map<String, String> headers,
			boolean badRequestIsEmpty, String accept) {
		Patience patience = PATIENCE.get();
		Instant deadline = null;
		int failures = 0;
		while (true) {
			HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(props.apiUrl() + path))
				.timeout(props.timeout())
				.header("User-Agent", userAgent)
				.header("Accept", accept);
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
				if (++failures < ATTEMPTS && ex.getCause() instanceof IOException) {
					sleep(Duration.ofSeconds(failures));
					continue;
				}
				throw ex;
			}
			learnPace(response);
			int status = response.statusCode();
			if (status == 200) {
				return response.body();
			}
			if (status == 404 || (status == 400 && badRequestIsEmpty)) {
				return null;
			}
			// Límite de peticiones: no es un fallo, hay que esperar lo que pida el proveedor (ADR-136)
			if (status == 429 || (status == 503 && busyIsLimit)) {
				Instant now = clock.instant();
				Instant until = now.plus(retryAfter(response));
				if (deadline == null) {
					deadline = now.plus(patience == null ? MAX_WAIT : MAX_JOB_WAIT);
				}
				if (!until.isAfter(deadline)) {
					log.info("{} asked to wait until {}", name, until);
					waitUntil(until, patience);
					continue;
				}
			}
			// Fallo pasajero del proveedor: se reintenta con espera creciente
			else if (status >= 500 && ++failures < ATTEMPTS) {
				sleep(Duration.ofSeconds(failures));
				continue;
			}
			log.warn("{} {} failed with {}: {}", name, path, status, abbreviate(response.body()));
			throw new ConnectorException(name + " responded " + status + ": " + abbreviate(response.body()),
					status == 401 || status == 403, status);
		}
	}

	// --- Límite de peticiones (ADR-136) ---------------------------------------------------------

	/** Quien importa en segundo plano: se le avisa mientras se espera, y puede lanzar para dejarlo. */
	interface Patience {

		void waiting(Instant until);

	}

	/** Lo que haga {@code work} en este hilo espera al proveedor lo que haga falta, hasta media hora. */
	static void patiently(Patience patience, Runnable work) {
		PATIENCE.set(patience);
		try {
			work.run();
		}
		finally {
			PATIENCE.remove();
		}
	}

	/** El proveedor dice en {@code X-RateLimit-Limit} cuántas peticiones por minuto admite: se va a ese ritmo. */
	ConnectorHttp followingMinuteLimit() {
		this.minuteLimit = true;
		return this;
	}

	/** El proveedor contesta 503 cuando está ocupado y pide volver luego (MusicBrainz): se espera como en un 429. */
	ConnectorHttp waitingWhenBusy() {
		this.busyIsLimit = true;
		return this;
	}

	private void learnPace(HttpResponse<?> response) {
		if (minuteLimit) {
			long limit = number(response, "X-RateLimit-Limit");
			if (limit > 0) {
				learned = Duration.ofMillis(60_000 / limit);
			}
		}
	}

	/** Lo que pide esperar el proveedor, o unos segundos si no lo dice. */
	private static Duration retryAfter(HttpResponse<?> response) {
		long asked = number(response, "Retry-After");
		return Duration.ofSeconds(asked > 0 ? asked + 1 : 5);
	}

	private static long number(HttpResponse<?> response, String header) {
		return response.headers().firstValue(header).filter(v -> v.matches("\\d{1,9}")).map(Long::parseLong).orElse(0L);
	}

	private void waitUntil(Instant until, Patience patience) {
		for (Instant now = clock.instant(); now.isBefore(until); now = clock.instant()) {
			if (patience != null) {
				patience.waiting(until);
			}
			Duration left = Duration.between(now, until);
			sleep(left.compareTo(WAIT_STEP) < 0 ? left : WAIT_STEP);
		}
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

	/**
	 * Otros nombres de una obra en un solo texto, para buscarla por ellos (ADR-186): sin repetir el
	 * título y solo los escritos con letras latinas (los demás no se teclean aquí). Null si no hay.
	 */
	static String aliases(String title, Collection<String> names) {
		java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
		int length = 0;
		for (String name : names) {
			String n = name.strip().replace(" · ", " - ");
			String key = n.toLowerCase(java.util.Locale.ROOT);
			if (n.isEmpty() || n.equalsIgnoreCase(title) || out.containsKey(key) || !n.matches("[\\p{IsLatin}\\p{IsCommon}\\p{M}]+")
					|| !n.matches(".*[\\p{L}\\p{N}].*") || length + n.length() + 3 > ALIASES) {
				continue;
			}
			out.put(key, n);
			length += n.length() + 3;
		}
		return out.isEmpty() ? null : String.join(" · ", out.values());
	}

	private static final int ALIASES = 1000;

	private synchronized void pace() {
		Duration interval = learned.compareTo(props.minInterval()) > 0 ? learned : props.minInterval();
		Instant next = lastRequest.plus(interval);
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

	/** Día de una fecha ISO (con o sin hora); null si falta o está incompleta («2024-05»). */
	static java.time.LocalDate day(String s) {
		try {
			return s == null || s.length() < 10 ? null : java.time.LocalDate.parse(s.substring(0, 10));
		}
		catch (java.time.format.DateTimeParseException ex) {
			return null;
		}
	}

	static String stringOf(Object o) {
		return o instanceof String s && !s.isBlank() ? s : null;
	}

	private static String abbreviate(String s) {
		return s == null ? "" : s.length() > 300 ? s.substring(0, 300) : s;
	}

}
