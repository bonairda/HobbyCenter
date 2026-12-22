package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.plain;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conector Open Library (libros; sin credenciales). Cada item es una obra ({@code OL…W});
 * autores, páginas, ISBN y editorial salen de la búsqueda y la sinopsis de la obra. Las
 * obras no publican fechas de cambio útiles, así que la sincronización incremental no
 * refresca nada.
 */
@Component
class OpenLibraryConnector implements CatalogConnector {

	static final String CODE = "OPENLIBRARY";

	private static final String FIELDS = "key,title,author_name,first_publish_year,cover_i,number_of_pages_median,isbn,publisher,"
			+ "subject,language,series_name,ratings_average,ratings_count";

	private static final int BATCH = 20;

	/** Con menos votos, la nota media no dice nada. */
	private static final int MIN_RATINGS = 5;

	private final ConnectorHttp http;

	OpenLibraryConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("Open Library", props.openlibrary(), props.userAgent(), json, clock);
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public List<String> credentialKeys() {
		return List.of();
	}

	@Override
	public void test(Map<String, String> credentials) {
		http.get("/search.json?q=tolkien&limit=1&fields=key", Map.of());
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		String clean = cleanQuery(q);
		if (clean.isEmpty()) {
			return List.of();
		}
		JsonNode result = http.get("/search.json?fields=" + FIELDS + "&limit=" + Math.clamp(limit, 1, 50) + "&q="
				+ encode(clean), Map.of());
		List<ExternalHit> hits = new ArrayList<>();
		if (result != null) {
			for (JsonNode d : result.path("docs")) {
				String id = workId(text(d.path("key")));
				if (id != null) {
					Integer year = d.path("first_publish_year").isInt() ? d.path("first_publish_year").asInt() : null;
					hits.add(new ExternalHit(id, text(d.path("title")), year, cover(d.path("cover_i"), "M"),
							List.of(text(d.path("author_name").path(0)))));
				}
			}
		}
		return hits;
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		List<String> ids = ids(externalIds);
		List<ExternalRecord> records = new ArrayList<>();
		for (int i = 0; i < ids.size(); i += BATCH) {
			List<String> chunk = ids.subList(i, Math.min(ids.size(), i + BATCH));
			String q = chunk.stream().map(id -> "key:/works/" + id).collect(Collectors.joining(" OR "));
			JsonNode result = http.get("/search.json?fields=" + FIELDS + "&limit=" + BATCH + "&q=" + encode(q), Map.of());
			if (result == null) {
				continue;
			}
			for (JsonNode d : result.path("docs")) {
				String id = workId(text(d.path("key")));
				if (id != null) {
					JsonNode work = http.get("/works/" + id + ".json", Map.of());
					records.add(toRecord(id, d, work, mapping));
				}
			}
		}
		return records;
	}

	/** Obras más leídas del mes. */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		java.util.Set<String> ids = new java.util.LinkedHashSet<>();
		for (int page = 1; ids.size() < limit; page++) {
			JsonNode result = http.get("/trending/monthly.json?limit=" + Math.clamp(limit, 1, 1000) + "&page=" + page, Map.of());
			int before = ids.size();
			if (result != null) {
				for (JsonNode w : result.path("works")) {
					String id = workId(text(w.path("key")));
					if (id != null && ids.size() < limit) {
						ids.add(id);
					}
				}
			}
			if (ids.size() == before) {
				break;
			}
		}
		return List.copyOf(ids);
	}

	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		return List.of();
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	private ExternalRecord toRecord(String id, JsonNode d, JsonNode work, Map<String, Object> mapping) {
		Map<String, Object> attributes = new LinkedHashMap<>();
		List<String> authors = new ArrayList<>();
		d.path("author_name").forEach(a -> authors.add(text(a)));
		attributes.put("authors", CardTraits.values(authors, 150, 20));
		// Para los filtros (ADR-231)
		List<String> subjects = new ArrayList<>();
		d.path("subject").forEach(s -> subjects.add(text(s)));
		attributes.put("genres", BookGenres.of(subjects));
		List<String> languages = new ArrayList<>();
		d.path("language").forEach(l -> languages.add(text(l)));
		attributes.put("languages", ConnectorHttp.mapValues(languages, mapping, "languages"));
		List<String> series = new ArrayList<>();
		d.path("series_name").forEach(s -> series.add(text(s)));
		attributes.put("saga", CardTraits.values(series, 150, 5));
		if (d.path("ratings_count").asInt(0) >= MIN_RATINGS && d.path("ratings_average").isNumber()) {
			attributes.put("rating", (int) Math.round(d.path("ratings_average").asDouble() * 20));
		}
		if (d.path("first_publish_year").isInt()) {
			attributes.put("year", String.valueOf(d.path("first_publish_year").asInt()));
		}
		if (d.path("number_of_pages_median").isInt()) {
			attributes.put("pages", d.path("number_of_pages_median").asInt());
		}
		attributes.put("isbn", isbn(d.path("isbn")));
		attributes.put("publisher", cut(blankToNull(text(d.path("publisher").path(0))), 200));
		String description = null;
		if (work != null) {
			JsonNode desc = work.path("description");
			description = plain(desc.isObject() ? text(desc.path("value")) : text(desc));
		}
		return new ExternalRecord(id, http.api() + "/works/" + id, null, null, null, text(d.path("title")), description,
				null, attributes, cover(d.path("cover_i"), "L"), List.of());
	}

	/** Primer ISBN-13 (o el primero que haya). */
	private static String isbn(JsonNode list) {
		String first = null;
		for (JsonNode n : list) {
			String v = text(n);
			if (v.length() == 13) {
				return v;
			}
			if (first == null && !v.isBlank()) {
				first = v;
			}
		}
		return first;
	}

	private String cover(JsonNode id, String size) {
		return id.isNumber() ? http.images() + "b/id/" + id.asLong() + "-" + size + ".jpg" : null;
	}

	private static String workId(String key) {
		String id = key.startsWith("/works/") ? key.substring(7) : key;
		return id.matches("OL\\d{1,12}W") ? id : null;
	}

	private static List<String> ids(Collection<String> externalIds) {
		return externalIds.stream().filter(id -> id != null && id.matches("OL\\d{1,12}W")).distinct().toList();
	}

}
