package com.hobbycenter.integration.internal;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conector IGDB (API v4). Autenticación de Twitch con client credentials: el token se
 * guarda en memoria hasta poco antes de caducar y se renueva si IGDB responde 401.
 * Las peticiones se espacian ({@code min-interval}) para respetar el límite de 4/s.
 *
 * <p>Solo se piden campos estables de la API; los ids de plataformas, géneros y modos
 * se traducen con el {@code mapping} de la integración (editable desde admin), así que
 * un id nuevo de IGDB no rompe la importación: simplemente se ignora.
 */
@Component
class IgdbConnector implements CatalogConnector {

	private static final Logger log = LoggerFactory.getLogger(IgdbConnector.class);

	static final String CODE = "IGDB";

	private static final int MAX_LIMIT = 500;

	private static final String GAME_FIELDS = "name,summary,url,first_release_date,updated_at,parent_game,"
			+ "cover.image_id,screenshots.image_id,platforms,genres,game_modes,total_rating,"
			+ "involved_companies.developer,involved_companies.publisher,involved_companies.company.name";

	private final IntegrationProperties.Igdb props;

	private final JsonMapper json;

	private final Clock clock;

	private final HttpClient http;

	private final Map<String, Token> tokens = new ConcurrentHashMap<>();

	private Instant lastRequest = Instant.EPOCH;

	IgdbConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.props = props.igdb();
		this.json = json;
		this.clock = clock;
		this.http = HttpClient.newBuilder()
			.connectTimeout(this.props.timeout())
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();
	}

	private record Token(String value, Instant expiresAt) {
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public List<String> credentialKeys() {
		return List.of("clientId", "clientSecret");
	}

	@Override
	public void test(Map<String, String> credentials) {
		tokens.remove(clientId(credentials));
		query(credentials, "games", "fields id; limit 1;");
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		String clean = q == null ? "" : q.replaceAll("[\"\\\\;]", " ").trim();
		if (clean.isEmpty()) {
			return List.of();
		}
		JsonNode result = query(credentials, "games", "search \"%s\"; fields name,first_release_date,cover.image_id,platforms; limit %d;"
			.formatted(clean, Math.clamp(limit, 1, 50)));
		List<ExternalHit> hits = new ArrayList<>();
		for (JsonNode g : result) {
			LocalDate date = date(g.path("first_release_date"));
			hits.add(new ExternalHit(text(g.path("id")), text(g.path("name")),
					date == null ? null : date.getYear(), image(g.path("cover"), "t_cover_big"),
					mapIds(g.path("platforms"), mapping, "platforms")));
		}
		return hits;
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		List<ExternalRecord> records = new ArrayList<>();
		for (List<String> chunk : chunks(numericIds(externalIds))) {
			String typeField = typeField(mapping);
			String fields = typeField == null ? GAME_FIELDS : GAME_FIELDS + "," + typeField;
			JsonNode result = query(credentials, "games",
					"fields %s; where id = (%s); limit %d;".formatted(fields, String.join(",", chunk), MAX_LIMIT));
			for (JsonNode g : result) {
				records.add(toRecord(g, mapping, typeField));
			}
		}
		return records;
	}

	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		List<String> ids = new ArrayList<>();
		int offset = 0;
		while (ids.size() < limit) {
			int page = Math.min(MAX_LIMIT, limit - ids.size());
			JsonNode result = query(credentials, "games",
					"fields id; where total_rating_count > 0 & parent_game = null & version_parent = null; sort total_rating_count desc; limit %d; offset %d;"
						.formatted(page, offset));
			if (result.isEmpty()) {
				break;
			}
			result.forEach(g -> ids.add(text(g.path("id"))));
			offset += page;
		}
		return ids;
	}

	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		List<String> changed = new ArrayList<>();
		for (List<String> chunk : chunks(numericIds(externalIds))) {
			JsonNode result = query(credentials, "games", "fields id; where id = (%s) & updated_at > %d; limit %d;"
				.formatted(String.join(",", chunk), since.getEpochSecond(), MAX_LIMIT));
			result.forEach(g -> changed.add(text(g.path("id"))));
		}
		return changed;
	}

	@Override
	public byte[] download(String url) {
		if (url == null || !url.startsWith(props.imageUrl() + "/")) {
			throw new ConnectorException("Image URL outside the IGDB CDN: " + url, false);
		}
		HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(props.timeout()).GET().build();
		HttpResponse<byte[]> response = send(request, HttpResponse.BodyHandlers.ofByteArray());
		if (response.statusCode() != 200) {
			throw new ConnectorException("Image download failed (" + response.statusCode() + "): " + url, false);
		}
		return response.body();
	}

	// --- Traducción ---------------------------------------------------------------

	private ExternalRecord toRecord(JsonNode g, Map<String, Object> mapping, String typeField) {
		Map<String, Object> attributes = new LinkedHashMap<>();
		attributes.put("platforms", mapIds(g.path("platforms"), mapping, "platforms"));
		attributes.put("genres", mapIds(g.path("genres"), mapping, "genres"));
		attributes.put("gameModes", mapIds(g.path("game_modes"), mapping, "gameModes"));
		attributes.put("developer", company(g, "developer"));
		attributes.put("publisher", company(g, "publisher"));
		if (g.hasNonNull("total_rating")) {
			attributes.put("rating", BigDecimal.valueOf(g.path("total_rating").asDouble())
				.setScale(0, RoundingMode.HALF_UP)
				.intValue());
		}
		String parent = g.hasNonNull("parent_game") ? text(g.path("parent_game")) : null;
		String typeCode = isDlc(g, mapping, typeField, parent) ? stringOf(mapping.get("dlcType")) : null;
		List<String> screenshots = new ArrayList<>();
		g.path("screenshots").forEach(s -> {
			String url = image(s, "t_screenshot_big");
			if (url != null) {
				screenshots.add(url);
			}
		});
		Instant updated = g.hasNonNull("updated_at") ? Instant.ofEpochSecond(g.path("updated_at").asLong()) : null;
		return new ExternalRecord(text(g.path("id")), blankToNull(text(g.path("url"))), updated, typeCode,
				typeCode == null ? null : parent, text(g.path("name")), blankToNull(text(g.path("summary"))),
				date(g.path("first_release_date")), attributes, image(g.path("cover"), "t_cover_big"), screenshots);
	}

	/**
	 * DLC/expansión: si el mapping indica el campo de tipo de IGDB ({@code typeField},
	 * p.ej. {@code game_type}) y sus valores ({@code dlcTypeIds}), se usan; si no, se
	 * considera DLC todo juego con {@code parent_game}.
	 */
	private static boolean isDlc(JsonNode g, Map<String, Object> mapping, String typeField, String parent) {
		if (stringOf(mapping.get("dlcType")) == null) {
			return false;
		}
		if (typeField != null && mapping.get("dlcTypeIds") instanceof List<?> ids && g.hasNonNull(typeField)) {
			String value = g.path(typeField).isObject() ? text(g.path(typeField).path("id"))
					: text(g.path(typeField));
			return ids.stream().map(String::valueOf).anyMatch(value::equals);
		}
		return parent != null;
	}

	private static String typeField(Map<String, Object> mapping) {
		String field = stringOf(mapping.get("typeField"));
		return field != null && field.matches("[a-z_]{1,40}") ? field : null;
	}

	private static String company(JsonNode g, String role) {
		for (JsonNode ic : g.path("involved_companies")) {
			if (ic.path(role).asBoolean(false)) {
				String name = text(ic.path("company").path("name"));
				if (!name.isBlank()) {
					return name.length() > 200 ? name.substring(0, 200) : name;
				}
			}
		}
		return null;
	}

	@SuppressWarnings("unchecked")
	private static List<String> mapIds(JsonNode ids, Map<String, Object> mapping, String key) {
		Map<String, Object> table = mapping.get(key) instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
		Set<String> values = new LinkedHashSet<>();
		for (JsonNode id : ids) {
			String raw = id.isObject() ? text(id.path("id")) : text(id);
			if (table.get(raw) instanceof String value) {
				values.add(value);
			}
		}
		return List.copyOf(values);
	}

	private String image(JsonNode image, String size) {
		String id = text(image.path("image_id"));
		return id.isBlank() || !id.matches("[A-Za-z0-9_-]+") ? null : props.imageUrl() + "/" + size + "/" + id + ".jpg";
	}

	private static LocalDate date(JsonNode epoch) {
		return epoch.isNumber() ? LocalDate.ofInstant(Instant.ofEpochSecond(epoch.asLong()), ZoneOffset.UTC) : null;
	}

	// --- HTTP ----------------------------------------------------------------------

	private JsonNode query(Map<String, String> credentials, String endpoint, String body) {
		for (int attempt = 0; attempt < 2; attempt++) {
			String token = token(credentials);
			HttpRequest request = HttpRequest.newBuilder(URI.create(props.apiUrl() + "/" + endpoint))
				.timeout(props.timeout())
				.header("Client-ID", clientId(credentials))
				.header("Authorization", "Bearer " + token)
				.header("Accept", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString(body))
				.build();
			pace();
			HttpResponse<String> response = send(request, HttpResponse.BodyHandlers.ofString());
			int status = response.statusCode();
			if (status == 200) {
				return json.readTree(response.body());
			}
			if (status == 401 && attempt == 0) {
				tokens.remove(clientId(credentials));
				continue;
			}
			if (status == 429 && attempt == 0) {
				sleep(Duration.ofSeconds(1));
				continue;
			}
			log.warn("IGDB {} failed with {}: {}", endpoint, status, abbreviate(response.body()));
			throw new ConnectorException("IGDB responded " + status + ": " + abbreviate(response.body()),
					status == 401 || status == 403);
		}
		throw new ConnectorException("IGDB rejected the request", true);
	}

	private String token(Map<String, String> credentials) {
		String clientId = clientId(credentials);
		Token cached = tokens.get(clientId);
		if (cached != null && cached.expiresAt().isAfter(clock.instant())) {
			return cached.value();
		}
		String secret = credentials.getOrDefault("clientSecret", "");
		if (secret.isBlank()) {
			throw new ConnectorException("Missing clientSecret", true);
		}
		String form = "client_id=" + encode(clientId) + "&client_secret=" + encode(secret)
				+ "&grant_type=client_credentials";
		HttpRequest request = HttpRequest.newBuilder(URI.create(props.tokenUrl()))
			.timeout(props.timeout())
			.header("Content-Type", "application/x-www-form-urlencoded")
			.POST(HttpRequest.BodyPublishers.ofString(form))
			.build();
		HttpResponse<String> response = send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) {
			throw new ConnectorException("Twitch authentication failed (" + response.statusCode() + ")", true);
		}
		JsonNode body = json.readTree(response.body());
		String value = text(body.path("access_token"));
		if (value.isBlank()) {
			throw new ConnectorException("Twitch returned no access token", true);
		}
		long expiresIn = body.path("expires_in").asLong(3600);
		Token token = new Token(value, clock.instant().plusSeconds(Math.max(60, expiresIn - 300)));
		tokens.put(clientId, token);
		return token.value();
	}

	private static String clientId(Map<String, String> credentials) {
		String id = credentials.getOrDefault("clientId", "");
		if (id.isBlank()) {
			throw new ConnectorException("Missing clientId", true);
		}
		return id;
	}

	private synchronized void pace() {
		Instant next = lastRequest.plus(props.minInterval());
		Instant now = clock.instant();
		if (next.isAfter(now)) {
			sleep(Duration.between(now, next));
		}
		lastRequest = clock.instant();
	}

	private <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) {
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

	private static List<String> numericIds(Collection<String> ids) {
		return ids.stream().filter(id -> id != null && id.matches("\\d{1,12}")).distinct().toList();
	}

	private static List<List<String>> chunks(List<String> ids) {
		List<List<String>> chunks = new ArrayList<>();
		for (int i = 0; i < ids.size(); i += MAX_LIMIT) {
			chunks.add(ids.subList(i, Math.min(ids.size(), i + MAX_LIMIT)));
		}
		return chunks;
	}

	private static String encode(String s) {
		return URLEncoder.encode(s, StandardCharsets.UTF_8);
	}

	private static String stringOf(Object o) {
		return o instanceof String s && !s.isBlank() ? s : null;
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s;
	}

	private static String abbreviate(String s) {
		return s == null ? "" : s.length() > 300 ? s.substring(0, 300) : s;
	}

	/** Texto de un nodo escalar; vacío si falta, es null o es un objeto. */
	private static String text(JsonNode n) {
		return n == null || n.isMissingNode() || n.isNull() || !n.isValueNode() ? "" : n.asString();
	}

}
