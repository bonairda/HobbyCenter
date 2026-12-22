package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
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
 * Conector Rebrickable (sets de LEGO; clave de API gratuita, una petición por segundo).
 * El nombre del tema se resuelve con la lista de temas, que se guarda en memoria. La
 * fecha de lanzamiento solo se conoce por año (atributo {@code year}).
 */
@Component
class RebrickableConnector implements CatalogConnector {

	static final String CODE = "REBRICKABLE";

	private final ConnectorHttp http;

	private final Map<Integer, String> themes = new ConcurrentHashMap<>();

	RebrickableConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("Rebrickable", props.rebrickable(), props.userAgent(), json, clock);
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public List<String> credentialKeys() {
		return List.of("apiKey");
	}

	@Override
	public void test(Map<String, String> credentials) {
		http.get("/themes/?page_size=1", auth(credentials));
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		String clean = cleanQuery(q);
		if (clean.isEmpty()) {
			return List.of();
		}
		JsonNode page = http.get("/sets/?page_size=" + Math.clamp(limit, 1, 50) + "&search=" + encode(clean),
				auth(credentials));
		List<ExternalHit> hits = new ArrayList<>();
		if (page != null) {
			for (JsonNode s : page.path("results")) {
				Integer year = s.path("year").isInt() ? s.path("year").asInt() : null;
				hits.add(new ExternalHit(text(s.path("set_num")), text(s.path("name")), year,
						blankToNull(text(s.path("set_img_url"))), List.of(text(s.path("set_num")))));
			}
		}
		return hits;
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		List<ExternalRecord> records = new ArrayList<>();
		for (String id : ids(externalIds)) {
			JsonNode s = http.get("/sets/" + encode(id) + "/", auth(credentials));
			if (s != null) {
				records.add(toRecord(s, credentials));
			}
		}
		return records;
	}

	/** Sets más recientes con más de 50 piezas (Rebrickable no publica popularidad). */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		List<String> ids = new ArrayList<>();
		int page = 1;
		while (ids.size() < limit && page <= 100) {
			JsonNode result = http.get("/sets/?ordering=-year,-num_parts&min_parts=50&page_size=" + Math.min(1000, limit)
					+ "&page=" + page, auth(credentials));
			if (result == null || result.path("results").isEmpty()) {
				break;
			}
			for (JsonNode s : result.path("results")) {
				if (ids.size() < limit) {
					ids.add(text(s.path("set_num")));
				}
			}
			if (result.path("next").isNull()) {
				break;
			}
			page++;
		}
		return ids;
	}

	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		List<String> changed = new ArrayList<>();
		for (String id : ids(externalIds)) {
			JsonNode s = http.get("/sets/" + encode(id) + "/", auth(credentials));
			Instant modified = s == null ? null : instant(text(s.path("last_modified_dt")));
			if (modified != null && modified.isAfter(since)) {
				changed.add(id);
			}
		}
		return changed;
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	private ExternalRecord toRecord(JsonNode s, Map<String, String> credentials) {
		Map<String, Object> attributes = new LinkedHashMap<>();
		attributes.put("setNumber", text(s.path("set_num")));
		if (s.path("year").isInt()) {
			attributes.put("year", String.valueOf(s.path("year").asInt()));
		}
		if (s.path("num_parts").isInt()) {
			attributes.put("pieces", s.path("num_parts").asInt());
		}
		// El tema principal y, aparte, el subtema: así se puede pedir todo Star Wars (ADR-231)
		String[] theme = String.valueOf(theme(s.path("theme_id").asInt(0), credentials)).split(" · ", 2);
		attributes.put("theme", theme[0].equals("null") ? null : cut(theme[0], 200));
		attributes.put("subtheme", theme.length > 1 ? cut(theme[1], 200) : null);
		return new ExternalRecord(text(s.path("set_num")), blankToNull(text(s.path("set_url"))),
				instant(text(s.path("last_modified_dt"))), null, null, text(s.path("name")), null, null, attributes,
				blankToNull(text(s.path("set_img_url"))), List.of());
	}

	/** Nombre del tema (con su tema padre si lo tiene), cargando la lista una vez. */
	private String theme(int id, Map<String, String> credentials) {
		if (id == 0) {
			return null;
		}
		if (!themes.containsKey(id)) {
			Map<Integer, String> names = new LinkedHashMap<>();
			Map<Integer, Integer> parents = new LinkedHashMap<>();
			JsonNode page = http.get("/themes/?page_size=1000", auth(credentials));
			if (page != null) {
				for (JsonNode t : page.path("results")) {
					names.put(t.path("id").asInt(), text(t.path("name")));
					if (t.path("parent_id").isInt()) {
						parents.put(t.path("id").asInt(), t.path("parent_id").asInt());
					}
				}
			}
			names.forEach((k, v) -> themes.put(k, parents.containsKey(k) && names.containsKey(parents.get(k))
					? names.get(parents.get(k)) + " · " + v : v));
		}
		return themes.get(id);
	}

	private static Map<String, String> auth(Map<String, String> credentials) {
		String key = credentials.getOrDefault("apiKey", "");
		if (key.isBlank()) {
			throw new ConnectorException("Missing apiKey", true);
		}
		return Map.of("Authorization", "key " + key);
	}

	private static List<String> ids(Collection<String> externalIds) {
		return externalIds.stream().filter(id -> id != null && id.matches("[A-Za-z0-9.-]{1,40}")).distinct().toList();
	}

	private static Instant instant(String s) {
		try {
			return s.isBlank() ? null : OffsetDateTime.parse(s).toInstant();
		}
		catch (DateTimeParseException ex) {
			return null;
		}
	}

}
