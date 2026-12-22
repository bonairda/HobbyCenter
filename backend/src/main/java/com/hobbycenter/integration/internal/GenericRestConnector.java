package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.encode;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conector configurable desde administración para cualquier API REST que devuelva JSON
 * (ADR-065): la configuración ({@code mapping.rest}) dice las rutas de búsqueda y de detalle
 * y dónde está cada dato en la respuesta, con rutas como {@code data.0.name} o
 * {@code images.large}. Así se añade una fuente nueva (p. ej. una API de cartas de One Piece)
 * sin tocar código.
 *
 * <pre>
 * rest: {
 *   baseUrl, authHeader, authPrefix,           // la clave va en las credenciales (apiKey)
 *   searchPath: "/cards?name={query}",  resultsPath: "data",
 *   detailPath: "/cards/{id}",          detailResultPath: "data",
 *   popularPath: "/cards?page=1",       // opcional
 *   idPath, titlePath, descriptionPath, imagePath, yearPath, releaseDatePath, urlPath,
 *   attributes: {"rarity": "rarity", "set": "set.name", "game": "=ONE_PIECE"}  // con «=», valor fijo
 * }
 * </pre>
 */
@Component
class GenericRestConnector implements CatalogConnector {

	static final String CODE = "GENERIC_REST";

	private final IntegrationProperties props;

	private final JsonMapper json;

	private final Clock clock;

	/** Un cliente por URL base (cada uno respeta su ritmo de peticiones). */
	private final Map<String, ConnectorHttp> clients = new ConcurrentHashMap<>();

	GenericRestConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.props = props;
		this.json = json;
		this.clock = clock;
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public List<String> credentialKeys() {
		return List.of("apiKey");
	}

	/** Configuración de la API dentro del mapping de la integración. */
	record Rest(String baseUrl, String authHeader, String authPrefix, String searchPath, String resultsPath,
			String detailPath, String detailResultPath, String popularPath, String idPath, String titlePath,
			String descriptionPath, String imagePath, String yearPath, String releaseDatePath, String urlPath,
			Map<String, String> attributes) {

		@SuppressWarnings("unchecked")
		static Rest of(Map<String, Object> mapping) {
			Object raw = mapping == null ? null : mapping.get("rest");
			if (!(raw instanceof Map<?, ?> m)) {
				throw new ConnectorException("The integration has no REST configuration (mapping.rest)", false);
			}
			Map<String, Object> r = (Map<String, Object>) m;
			Map<String, String> attrs = new LinkedHashMap<>();
			if (r.get("attributes") instanceof Map<?, ?> a) {
				a.forEach((k, v) -> {
					if (k != null && v != null && !v.toString().isBlank()) {
						attrs.put(k.toString(), v.toString());
					}
				});
			}
			return new Rest(str(r, "baseUrl"), str(r, "authHeader"), str(r, "authPrefix"), str(r, "searchPath"),
					str(r, "resultsPath"), str(r, "detailPath"), str(r, "detailResultPath"), str(r, "popularPath"),
					orDefault(str(r, "idPath"), "id"), orDefault(str(r, "titlePath"), "name"), str(r, "descriptionPath"),
					str(r, "imagePath"), str(r, "yearPath"), str(r, "releaseDatePath"), str(r, "urlPath"), attrs);
		}

		private static String str(Map<String, Object> m, String key) {
			Object v = m.get(key);
			return v == null || v.toString().isBlank() ? null : v.toString().strip();
		}

		private static String orDefault(String v, String d) {
			return v == null ? d : v;
		}

	}

	/**
	 * Valida la configuración: URL https (o http solo con direcciones privadas permitidas en
	 * local), rutas de búsqueda y detalle con su marcador, y host público.
	 */
	void validate(Map<String, Object> mapping) {
		Rest rest = Rest.of(mapping);
		if (rest.baseUrl() == null || !rest.baseUrl().matches("https?://[^\\s/?#]+(/\\S*)?")) {
			throw new ConnectorException("rest.baseUrl must be an http(s) URL", false);
		}
		if (!props.allowPrivateAddresses() && !rest.baseUrl().startsWith("https://")) {
			throw new ConnectorException("rest.baseUrl must use https", false);
		}
		if (rest.searchPath() == null || !rest.searchPath().contains("{query}")) {
			throw new ConnectorException("rest.searchPath must contain {query}", false);
		}
		if (rest.detailPath() == null || !rest.detailPath().contains("{id}")) {
			throw new ConnectorException("rest.detailPath must contain {id}", false);
		}
		requirePublicHost(rest.baseUrl());
	}

	/** Valor fijo de un atributo en la configuración; null si sale de la respuesta o no está. */
	static String constant(Map<String, Object> mapping, String attribute) {
		String path = attribute == null || mapping == null || !(mapping.get("rest") instanceof Map<?, ?>) ? null
				: Rest.of(mapping).attributes().get(attribute);
		return path == null || !path.startsWith("=") ? null : path.substring(1).strip();
	}

	@Override
	public void test(Map<String, String> credentials) {
		// La prueba real la hace IntegrationService con la configuración (testWith)
	}

	/** Prueba: una búsqueda sencilla debe responder. */
	void testWith(Map<String, String> credentials, Map<String, Object> mapping) {
		search(credentials, mapping, "a", 1);
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String query,
			int limit) {
		Rest rest = Rest.of(mapping);
		String clean = ConnectorHttp.cleanQuery(query);
		if (clean.isEmpty()) {
			return List.of();
		}
		JsonNode root = http(rest).getOrEmpty(rest.searchPath().replace("{query}", encode(clean)), headers(rest, credentials));
		List<ExternalHit> hits = new ArrayList<>();
		for (JsonNode node : list(at(root, rest.resultsPath()))) {
			String id = text(at(node, rest.idPath()));
			if (id == null || hits.size() >= limit) {
				continue;
			}
			hits.add(new ExternalHit(id, orId(text(at(node, rest.titlePath())), id), year(rest, node), image(rest, node),
					List.of()));
		}
		return hits;
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		Rest rest = Rest.of(mapping);
		List<ExternalRecord> records = new ArrayList<>();
		for (String id : externalIds) {
			if (id == null || id.isBlank() || id.length() > 200) {
				continue;
			}
			String path = rest.detailPath().replace("{id}", encode(id));
			JsonNode root = http(rest).get(path, headers(rest, credentials));
			JsonNode node = at(root, rest.detailResultPath());
			if (node == null || node.isMissingNode() || node.isNull()) {
				continue;
			}
			if (node.isArray()) {
				node = node.path(0);
			}
			Map<String, Object> attributes = new LinkedHashMap<>();
			for (Map.Entry<String, String> a : rest.attributes().entrySet()) {
				// «=ONE_PIECE»: un valor fijo, p. ej. el juego en una fuente de un solo juego de cartas (ADR-211)
				Object value = a.getValue().startsWith("=") ? a.getValue().substring(1).strip()
						: value(at(node, a.getValue()));
				if (value != null) {
					attributes.put(a.getKey(), value);
				}
			}
			String url = text(at(node, rest.urlPath()));
			records.add(new ExternalRecord(id, url != null && url.startsWith("http") ? url : rest.baseUrl() + path, null,
					null, null, orId(text(at(node, rest.titlePath())), id),
					ConnectorHttp.plain(text(at(node, rest.descriptionPath()))), date(text(at(node, rest.releaseDatePath()))),
					attributes, image(rest, node), List.of()));
		}
		return records;
	}

	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		// Sin configuración aquí (la importación completa usa popularWith)
		return List.of();
	}

	/** Ids de la ruta de «populares» si está configurada. */
	List<String> popularWith(Map<String, String> credentials, Map<String, Object> mapping, int limit) {
		Rest rest = Rest.of(mapping);
		if (rest.popularPath() == null) {
			return List.of();
		}
		JsonNode root = http(rest).getOrEmpty(rest.popularPath(), headers(rest, credentials));
		List<String> ids = new ArrayList<>();
		for (JsonNode node : list(at(root, rest.resultsPath()))) {
			String id = text(at(node, rest.idPath()));
			if (id != null && ids.size() < limit) {
				ids.add(id);
			}
		}
		return ids;
	}

	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		return List.of();
	}

	@Override
	public byte[] download(String url) {
		// Solo imágenes por https (o de la propia API) y de hosts públicos
		if (url == null || !(url.startsWith("https://") || props.allowPrivateAddresses())) {
			throw new ConnectorException("Image URL not allowed: " + url, false);
		}
		requirePublicHost(url);
		String base = url.substring(0, url.indexOf('/', url.indexOf("//") + 2) < 0 ? url.length()
				: url.indexOf('/', url.indexOf("//") + 2));
		return http(base, base + "/").download(url);
	}

	// --- Utilidades ---------------------------------------------------------------------------

	private ConnectorHttp http(Rest rest) {
		if (rest.baseUrl() == null) {
			throw new ConnectorException("rest.baseUrl is required", false);
		}
		requirePublicHost(rest.baseUrl());
		return http(rest.baseUrl().replaceAll("/+$", ""), rest.baseUrl());
	}

	private ConnectorHttp http(String api, String images) {
		return clients.computeIfAbsent(api, k -> {
			if (clients.size() > 50) {
				clients.clear();
			}
			return new ConnectorHttp("API " + URI.create(api).getHost(),
					new IntegrationProperties.Provider(api, images, Duration.ofMillis(200), Duration.ofSeconds(20)),
					props.userAgent(), json, clock, java.net.http.HttpClient.Redirect.NEVER);
		});
	}

	private static Map<String, String> headers(Rest rest, Map<String, String> credentials) {
		String key = credentials.get("apiKey");
		if (rest.authHeader() == null || key == null || key.isBlank()) {
			return Map.of();
		}
		return Map.of(rest.authHeader(), (rest.authPrefix() == null ? "" : rest.authPrefix()) + key);
	}

	/** Evita que una API configurada apunte a la red interna (salvo en local). */
	private void requirePublicHost(String url) {
		if (props.allowPrivateAddresses()) {
			return;
		}
		try {
			com.hobbycenter.shared.web.PublicAddresses.requirePublicHost(url);
		}
		catch (IllegalArgumentException ex) {
			throw new ConnectorException(ex.getMessage(), false);
		}
	}

	private static String image(Rest rest, JsonNode node) {
		String url = text(at(node, rest.imagePath()));
		if (url == null) {
			return null;
		}
		if (url.startsWith("//")) {
			return "https:" + url;
		}
		if (url.startsWith("/")) {
			// Ruta absoluta del mismo servidor que la API
			return URI.create(rest.baseUrl()).resolve(url).toString();
		}
		return url.startsWith("http") ? url : null;
	}

	private static Integer year(Rest rest, JsonNode node) {
		String y = text(at(node, rest.yearPath()));
		if (y == null) {
			LocalDate d = date(text(at(node, rest.releaseDatePath())));
			return d == null ? null : d.getYear();
		}
		return y.matches("\\d{4}.*") ? Integer.valueOf(y.substring(0, 4)) : null;
	}

	private static LocalDate date(String value) {
		if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
			return null;
		}
		try {
			return LocalDate.parse(value.substring(0, 10));
		}
		catch (RuntimeException ex) {
			return null;
		}
	}

	private static String orId(String title, String id) {
		return title == null ? id : title;
	}

	/**
	 * Valor en una ruta con puntos: {@code a.b}, {@code a.0.b} o {@code a[0].b}; vacía o null =
	 * el propio nodo.
	 */
	static JsonNode at(JsonNode node, String path) {
		if (node == null) {
			return null;
		}
		if (path == null || path.isBlank() || path.equals("$")) {
			return node;
		}
		JsonNode current = node;
		for (String part : path.replaceAll("^\\$\\.?", "").replace("[", ".").replace("]", "").split("\\.")) {
			if (part.isEmpty()) {
				continue;
			}
			if (current == null || current.isMissingNode() || current.isNull()) {
				return null;
			}
			current = part.matches("\\d+") && current.isArray() ? current.path(Integer.parseInt(part)) : current.path(part);
		}
		return current == null || current.isMissingNode() ? null : current;
	}

	private static List<JsonNode> list(JsonNode node) {
		List<JsonNode> out = new ArrayList<>();
		if (node == null) {
			return out;
		}
		if (node.isArray()) {
			node.forEach(out::add);
		}
		else if (node.isObject()) {
			out.add(node);
		}
		return out;
	}

	private static String text(JsonNode node) {
		if (node == null || node.isNull() || node.isArray() || node.isObject()) {
			return null;
		}
		String s = node.asString("").strip();
		return s.isEmpty() ? null : s;
	}

	/** Números como número, booleanos como booleano, listas de textos como lista; lo demás, texto. */
	private static Object value(JsonNode node) {
		if (node == null || node.isNull()) {
			return null;
		}
		if (node.isIntegralNumber()) {
			return node.asLong();
		}
		if (node.isNumber()) {
			return node.decimalValue();
		}
		if (node.isBoolean()) {
			return node.asBoolean();
		}
		if (node.isArray()) {
			List<String> values = new ArrayList<>();
			node.forEach(n -> {
				String t = text(n);
				if (t != null) {
					values.add(t);
				}
			});
			return values.isEmpty() ? null : values;
		}
		return text(node);
	}

}
