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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conector Open Library (libros; sin credenciales). Cada item es una obra ({@code OL…W});
 * autores, páginas, ISBN y editorial salen de la búsqueda y la sinopsis de la obra. El título de
 * la obra suele ser el inglés: el español es el de su edición en español (ADR-233).
 */
@Component
class OpenLibraryConnector implements CatalogConnector {

	static final String CODE = "OPENLIBRARY";

	static final String FIELDS = "key,title,author_name,first_publish_year,cover_i,number_of_pages_median,isbn,publisher,"
			+ "subject,language,series_name,ratings_average,ratings_count";

	private static final int BATCH = 20;

	private static final int PAGE = 1000;

	private static final int MAX_PAGES = 60;

	/** Personas que lo tienen en su lista de lectura para entrar en el catálogo (unos 22.000 libros). */
	private static final int READERS = 50;

	private static final int SPANISH_READERS = 20;

	private static final int NEW_BOOKS = 300;

	/** Un clásico tiene miles de ISBN: con estos se encuentran las ediciones que hay en una estantería. */
	private static final int MAX_CODES = 40;

	/** ISBN de España, México, Argentina, Colombia y Chile. */
	private static final Pattern SPANISH_ISBN = Pattern.compile("978(84|607|970|968|950|987|958|956).*");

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
				+ encode(clean + only()), Map.of());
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
			Map<String, String> spanish = spanishTitles(q);
			for (JsonNode d : result.path("docs")) {
				String id = workId(text(d.path("key")));
				if (id != null) {
					JsonNode work = http.get("/works/" + id + ".json", Map.of());
					records.add(toRecord(id, d, work, mapping, spanish.get(id)));
				}
			}
		}
		return records;
	}

	/**
	 * Por cuánta gente los tiene en su lista de lectura (ADR-233): los más leídos, después los que están
	 * publicados en español aunque los lea menos gente y, al final, lo que se lee este mes.
	 */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		Set<String> ids = new LinkedHashSet<>();
		String sorted = "/search.json?fields=key&sort=readinglog&q=";
		collect(ids, limit, sorted + encode("readinglog_count:[" + READERS + " TO *]"), "docs");
		collect(ids, limit, sorted + encode("language:spa AND readinglog_count:[" + SPANISH_READERS + " TO *]"), "docs");
		collect(ids, limit, "/trending/monthly.json?", "works");
		return List.copyOf(ids);
	}

	/** Lo que se añade a cada búsqueda para quedarse con una parte de su catálogo. */
	String only() {
		return "";
	}

	final void collect(Set<String> ids, int limit, String path, String list) {
		for (int page = 1; ids.size() < limit && page <= MAX_PAGES; page++) {
			JsonNode result = http.get(path + "&limit=" + PAGE + "&page=" + page, Map.of());
			int read = 0;
			if (result != null) {
				for (JsonNode w : result.path(list)) {
					String id = workId(text(w.path("key")));
					read++;
					if (id != null && ids.size() < limit) {
						ids.add(id);
					}
				}
			}
			// La última página viene a medias; una llena puede no traer nada nuevo si ya salió en otra lista
			if (read < PAGE) {
				break;
			}
		}
	}

	/** Las obras no dicen cuándo cambian: lo que se añade es lo que se lee este mes y aún no estaba. */
	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		if (externalIds.isEmpty()) {
			return List.of();
		}
		Set<String> ids = new LinkedHashSet<>();
		collect(ids, NEW_BOOKS, "/trending/monthly.json?", "works");
		ids.removeAll(new HashSet<>(externalIds));
		return List.copyOf(ids);
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	/** Título de la edición en español de cada obra que la tiene. */
	private Map<String, String> spanishTitles(String works) {
		JsonNode result = http.get("/search.json?fields=key,editions,editions.title,editions.language&limit=" + BATCH + "&q="
				+ encode("(" + works + ") AND language:spa"), Map.of());
		Map<String, String> titles = new HashMap<>();
		for (JsonNode d : result == null ? List.<JsonNode>of() : result.path("docs")) {
			JsonNode edition = d.path("editions").path("docs").path(0);
			// Una edición marcada con varios idiomas no dice en cuál está el título
			if (edition.path("language").size() == 1 && "spa".equals(text(edition.path("language").path(0)))) {
				String title = text(edition.path("title")).replaceFirst("\\s*[(\\[][^)\\]]*[)\\]]?\\s*$", "").strip();
				if (!title.isEmpty()) {
					titles.put(workId(text(d.path("key"))), title);
				}
			}
		}
		return titles;
	}

	/** ISBN-13 de sus ediciones, primero las de países de habla hispana. */
	private static List<String> codes(JsonNode isbns) {
		List<String> all = new ArrayList<>();
		isbns.forEach(n -> all.add(text(n)));
		List<String> valid = all.stream().filter(c -> c.matches("97[89]\\d{10}")).distinct().toList();
		return Stream.concat(valid.stream().filter(c -> SPANISH_ISBN.matcher(c).matches()),
				valid.stream().filter(c -> !SPANISH_ISBN.matcher(c).matches()))
			.limit(MAX_CODES)
			.toList();
	}

	private ExternalRecord toRecord(String id, JsonNode d, JsonNode work, Map<String, Object> mapping, String spanish) {
		Map<String, Object> attributes = new LinkedHashMap<>();
		List<String> authors = new ArrayList<>();
		d.path("author_name").forEach(a -> authors.add(text(a)));
		attributes.put("authors", CardTraits.values(authors, 150, 20));
		// Para los filtros (ADR-231)
		List<String> subjects = new ArrayList<>();
		d.path("subject").forEach(s -> subjects.add(text(s)));
		attributes.put("genres", genres(subjects));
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
		publisher(attributes, d.path("publisher"));
		String description = null;
		if (work != null) {
			JsonNode desc = work.path("description");
			description = plain(desc.isObject() ? text(desc.path("value")) : text(desc));
		}
		String title = text(d.path("title"));
		return new ExternalRecord(id, http.api() + "/works/" + id, null, null, null, title, description, null, attributes,
				cover(d.path("cover_i"), "L"), List.of(),
				spanish == null || spanish.equalsIgnoreCase(title) ? null : Map.of("es", spanish), null, null,
				codes(d.path("isbn")), List.of());
	}

	List<String> genres(List<String> subjects) {
		return BookGenres.of(subjects);
	}

	void publisher(Map<String, Object> attributes, JsonNode publishers) {
		attributes.put("publisher", cut(blankToNull(text(publishers.path(0))), 200));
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
