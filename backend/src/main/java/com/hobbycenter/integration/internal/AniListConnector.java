package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.mapValues;
import static com.hobbycenter.integration.internal.ConnectorHttp.plain;
import static com.hobbycenter.integration.internal.ConnectorHttp.stringOf;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conector AniList (GraphQL, sin credenciales; entre 30 y 90 peticiones por minuto, según avise). Importa anime
 * (tipo de la integración) y manga (tipo {@code mangaType} del mapping); los ids de
 * AniList son únicos entre ambos. Formato y estado se guardan con los códigos de
 * AniList; los géneros se traducen con el mapping. Nunca importa contenido adulto.
 */
@Component
class AniListConnector implements CatalogConnector {

	static final String CODE = "ANILIST";

	private static final int PAGE = 50;

	/** AniList no pasa de 5 000 resultados por consulta. */
	private static final int MAX_PAGES = 5000 / PAGE;

	/** Por debajo, el manhwa y el manhua que se añaden aparte son fichas casi vacías. */
	private static final int MIN_READERS = 50;

	private static final Map<String, String> ORIGINS = Map.of("JP", "MANGA", "KR", "MANHWA", "CN", "MANHUA", "TW",
			"MANHUA");

	private static final java.util.Set<String> DEMOGRAPHICS = java.util.Set.of("Shounen", "Seinen", "Shoujo", "Josei", "Kids");

	/** Cuánto tiene que pegarle una etiqueta a la obra, según los votos de AniList (0-100). */
	private static final int MIN_TAG_RANK = 50;

	private static final String FIELDS = """
			id type format countryOfOrigin status episodes chapters volumes genres averageScore siteUrl updatedAt
			season source tags { name rank isAdult isMediaSpoiler }
			title { romaji english native } synonyms description(asHtml: false) startDate { year month day }
			coverImage { extraLarge large } bannerImage
			studios(isMain: true) { nodes { name } }
			staff(perPage: 6, sort: RELEVANCE) { edges { role node { name { full } } } }
			relations { edges { relationType(version: 2) node { id } } }
			""";

	/**
	 * Relaciones de AniList (lo que es la otra obra para esta) en las de {@code item_relations}
	 * (ADR-160). Con «<», la relación va de la otra obra a esta.
	 */
	private static final Map<String, String> RELATIONS = Map.of("PREQUEL", "SEQUEL_OF", "SEQUEL", "<SEQUEL_OF",
			"SOURCE", "ADAPTATION_OF", "ADAPTATION", "<ADAPTATION_OF", "PARENT", "SIDE_STORY_OF", "SIDE_STORY",
			"<SIDE_STORY_OF", "SPIN_OFF", "<SIDE_STORY_OF", "ALTERNATIVE", "VARIANT_OF");

	private final ConnectorHttp http;

	AniListConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("AniList", props.anilist(), props.userAgent(), json, clock).followingMinuteLimit();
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
		query("query { Page(perPage: 1) { media(type: ANIME) { id } } }", Map.of());
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		String clean = cleanQuery(q);
		if (clean.isEmpty()) {
			return List.of();
		}
		JsonNode media = query("""
				query ($q: String, $n: Int) { Page(perPage: $n) { media(search: $q, isAdult: false, sort: SEARCH_MATCH) {
				  id type format title { romaji english } startDate { year } coverImage { large } } } }
				""", Map.of("q", clean, "n", Math.clamp(limit, 1, 50))).path("Page").path("media");
		List<ExternalHit> hits = new ArrayList<>();
		for (JsonNode m : media) {
			Integer year = m.path("startDate").path("year").isInt() ? m.path("startDate").path("year").asInt() : null;
			hits.add(new ExternalHit(text(m.path("id")), title(m), year, blankToNull(text(m.path("coverImage").path("large"))),
					List.of(text(m.path("type")) + " · " + text(m.path("format")))));
		}
		return hits;
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		List<ExternalRecord> records = new ArrayList<>();
		for (List<Integer> chunk : chunks(ids(externalIds))) {
			JsonNode media = query("query ($ids: [Int]) { Page(perPage: " + PAGE + ") { media(id_in: $ids, isAdult: false) { "
					+ FIELDS + " } } }", Map.of("ids", chunk)).path("Page").path("media");
			for (JsonNode m : media) {
				records.add(toRecord(m, mapping));
			}
		}
		return records;
	}

	/**
	 * Alterna anime y manga por popularidad. AniList solo deja recorrer 5 000 títulos por consulta: si
	 * el límite pide más, sigue con el manhwa y el manhua que no entraron entre los mangas (ADR-138).
	 */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		Set<String> ids = new LinkedHashSet<>();
		List<String> types = new ArrayList<>(List.of("ANIME", "MANGA"));
		int lastManga = Integer.MAX_VALUE;
		for (int page = 1; page <= MAX_PAGES && !types.isEmpty() && ids.size() < limit; page++) {
			for (String type : List.copyOf(types)) {
				JsonNode media = query("query ($p: Int) { Page(page: $p, perPage: " + PAGE + ") { media(type: " + type
						+ ", isAdult: false, sort: POPULARITY_DESC) { id popularity } } }", Map.of("p", page))
					.path("Page")
					.path("media");
				boolean news = false;
				for (JsonNode m : media) {
					news |= ids.add(text(m.path("id")));
					if ("MANGA".equals(type)) {
						lastManga = m.path("popularity").asInt(0);
					}
				}
				if (!news) {
					types.remove(type);
				}
			}
		}
		if (ids.size() < limit && types.contains("MANGA")) {
			ids.addAll(otherOrigins(lastManga));
		}
		return ids.stream().limit(limit).toList();
	}

	/** Manhwa y manhua con menos lectores que {@code below} (incluido), de más a menos populares. */
	private List<String> otherOrigins(int below) {
		Map<String, Integer> found = new LinkedHashMap<>();
		for (String country : List.of("KR", "CN", "TW")) {
			boolean news = true;
			for (int page = 1; page <= MAX_PAGES && news; page++) {
				JsonNode media = query("query ($p: Int, $below: Int) { Page(page: $p, perPage: " + PAGE
						+ ") { media(type: MANGA, countryOfOrigin: " + country + ", isAdult: false, popularity_lesser: $below, "
						+ "popularity_greater: " + (MIN_READERS - 1) + ", sort: POPULARITY_DESC) { id popularity } } }",
						Map.of("p", page, "below", below + 1))
					.path("Page")
					.path("media");
				news = false;
				for (JsonNode m : media) {
					news |= found.put(text(m.path("id")), m.path("popularity").asInt(0)) == null;
				}
			}
		}
		return found.entrySet()
			.stream()
			.sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
			.map(Map.Entry::getKey)
			.toList();
	}

	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		List<String> changed = new ArrayList<>();
		for (List<Integer> chunk : chunks(ids(externalIds))) {
			JsonNode media = query("query ($ids: [Int]) { Page(perPage: " + PAGE + ") { media(id_in: $ids) { id updatedAt } } }",
					Map.of("ids", chunk)).path("Page").path("media");
			for (JsonNode m : media) {
				if (m.path("updatedAt").asLong(0) > since.getEpochSecond()) {
					changed.add(text(m.path("id")));
				}
			}
		}
		return changed;
	}

	// --- Listas de personas (ADR-135) --------------------------------------------------------

	/** Una parte de la lista pública de una persona (500 entradas). */
	JsonNode memberList(String username, String type, int chunk) {
		JsonNode body = http.post("", Map.of("query", """
				query ($user: String, $type: MediaType, $chunk: Int) {
				  MediaListCollection(userName: $user, type: $type, chunk: $chunk, perChunk: 500) { hasNextChunk
				    lists { entries { status score(format: POINT_10) progress notes
				      startedAt { year month day } completedAt { year month day }
				      media { id isAdult title { romaji english } } } } } }
				""", "variables", Map.of("user", username, "type", type, "chunk", chunk)), Map.of());
		// AniList responde 404 si la persona no existe o su perfil es privado
		if (body == null || body.path("data").path("MediaListCollection").isNull()) {
			throw new MemberListReader.ListNotFound();
		}
		return body.path("data").path("MediaListCollection");
	}

	/** Id de AniList de cada número de MyAnimeList. Van cinco páginas por petición, por su límite. */
	Map<String, String> byMyAnimeListIds(Collection<String> malIds, boolean manga) {
		Map<String, String> out = new java.util.HashMap<>();
		List<List<Integer>> chunks = chunks(ids(malIds));
		for (int i = 0; i < chunks.size(); i += 5) {
			StringBuilder pages = new StringBuilder();
			StringBuilder params = new StringBuilder();
			Map<String, Object> variables = new LinkedHashMap<>();
			for (int j = i; j < Math.min(i + 5, chunks.size()); j++) {
				String v = "p" + (j - i);
				params.append(" $").append(v).append(": [Int]");
				pages.append(v)
					.append(": Page(perPage: " + PAGE + ") { media(idMal_in: $" + v + ", type: " + (manga ? "MANGA" : "ANIME")
							+ ", isAdult: false) { id idMal } } ");
				variables.put(v, chunks.get(j));
			}
			JsonNode data = query("query (" + params + ") { " + pages + "}", variables);
			variables.keySet()
				.forEach(v -> data.path(v)
					.path("media")
					.forEach(m -> out.put(text(m.path("idMal")), text(m.path("id")))));
		}
		return out;
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	// --- Traducción ------------------------------------------------------------------------

	private ExternalRecord toRecord(JsonNode m, Map<String, Object> mapping) {
		boolean manga = "MANGA".equals(text(m.path("type")));
		Map<String, Object> attributes = new LinkedHashMap<>();
		attributes.put("format", blankToNull(text(m.path("format"))));
		attributes.put("status", blankToNull(text(m.path("status"))));
		List<String> genres = new ArrayList<>();
		m.path("genres").forEach(g -> genres.add(text(g)));
		attributes.put("genres", mapValues(genres, mapping, "genres"));
		// Para los filtros (ADR-231)
		attributes.put("source", blankToNull(text(m.path("source"))));
		List<String> tags = new ArrayList<>();
		List<String> demographic = new ArrayList<>();
		for (JsonNode tag : m.path("tags")) {
			String name = text(tag.path("name"));
			if (DEMOGRAPHICS.contains(name)) {
				demographic.add(name.toUpperCase(java.util.Locale.ROOT));
			}
			// Lo que destripa la historia no se enseña, y lo que casi nadie ha votado no dice nada
			else if (tag.path("rank").asInt(0) >= MIN_TAG_RANK && !tag.path("isAdult").asBoolean(false)
					&& !tag.path("isMediaSpoiler").asBoolean(false)) {
				tags.add(name);
			}
		}
		attributes.put("demographic", demographic);
		attributes.put("tags", mapValues(tags, mapping, "tags"));
		if (m.path("averageScore").isInt()) {
			attributes.put("score", m.path("averageScore").asInt());
		}
		attributes.put("originalTitle", cut(blankToNull(first(text(m.path("title").path("native")),
				text(m.path("title").path("romaji")))), 300));
		// Cómo se llama en otros sitios («Ataque a los titanes»), para encontrarlo (ADR-186)
		List<String> names = new ArrayList<>(List.of(text(m.path("title").path("romaji"))));
		m.path("synonyms").forEach(s -> names.add(text(s)));
		attributes.put("aliases", ConnectorHttp.aliases(title(m), names));
		if (manga) {
			// Es su sección del hobby (ADR-195): sin ella no saldría en ninguna
			attributes.put("origin", "NOVEL".equals(text(m.path("format"))) ? "NOVEL"
					: ORIGINS.getOrDefault(text(m.path("countryOfOrigin")), "MANGA"));
			putInt(attributes, "chapters", m.path("chapters"));
			putInt(attributes, "volumes", m.path("volumes"));
			attributes.put("author", cut(author(m), 200));
		}
		else {
			attributes.put("origin", "ANIME");
			putInt(attributes, "episodes", m.path("episodes"));
			attributes.put("season", blankToNull(text(m.path("season"))));
			JsonNode studio = m.path("studios").path("nodes").path(0);
			attributes.put("studio", cut(blankToNull(text(studio.path("name"))), 200));
		}
		String cover = blankToNull(first(text(m.path("coverImage").path("extraLarge")), text(m.path("coverImage").path("large"))));
		String banner = blankToNull(text(m.path("bannerImage")));
		Instant updated = m.path("updatedAt").isNumber() ? Instant.ofEpochSecond(m.path("updatedAt").asLong()) : null;
		return new ExternalRecord(text(m.path("id")), blankToNull(text(m.path("siteUrl"))), updated,
				manga ? stringOf(mapping.get("mangaType")) : null, null, title(m), plain(text(m.path("description"))),
				date(m.path("startDate")), attributes, cover, banner == null ? List.of() : List.of(banner),
				blankToNull(text(m.path("title").path("english"))) == null ? null
						: Map.of("en", cut(text(m.path("title").path("english")), 300)),
				null, related(m));
	}

	/** Precuelas, secuelas, obra original, adaptaciones e historias paralelas (OVA, especiales…). */
	static Map<String, String> related(JsonNode m) {
		Map<String, String> out = new java.util.TreeMap<>();
		m.path("relations").path("edges").forEach(e -> {
			String type = RELATIONS.get(text(e.path("relationType")));
			String id = text(e.path("node").path("id"));
			if (type != null && !id.isEmpty()) {
				out.putIfAbsent(id, type);
			}
		});
		return out.isEmpty() ? null : out;
	}

	/** Autor del manga: «Story & Art» o, si no, «Story». */
	private static String author(JsonNode m) {
		String story = null;
		for (JsonNode e : m.path("staff").path("edges")) {
			String role = text(e.path("role"));
			String name = text(e.path("node").path("name").path("full"));
			if (role.startsWith("Story & Art")) {
				return blankToNull(name);
			}
			if (story == null && role.startsWith("Story")) {
				story = blankToNull(name);
			}
		}
		return story;
	}

	static String title(JsonNode m) {
		return first(text(m.path("title").path("english")), text(m.path("title").path("romaji")));
	}

	/** Fecha de la lista de una persona: solo si está entera. */
	static LocalDate fullDate(JsonNode d) {
		return d.path("month").isInt() && d.path("day").isInt() ? date(d) : null;
	}

	private static LocalDate date(JsonNode d) {
		if (!d.path("year").isInt()) {
			return null;
		}
		int month = d.path("month").isInt() ? d.path("month").asInt() : 1;
		int day = d.path("day").isInt() ? d.path("day").asInt() : 1;
		try {
			return LocalDate.of(d.path("year").asInt(), month, day);
		}
		catch (java.time.DateTimeException ex) {
			return null;
		}
	}

	private static void putInt(Map<String, Object> attributes, String key, JsonNode n) {
		if (n.isInt()) {
			attributes.put(key, n.asInt());
		}
	}

	private static String first(String a, String b) {
		return a == null || a.isBlank() ? b : a;
	}

	private JsonNode query(String query, Map<String, Object> variables) {
		JsonNode body = http.post("", Map.of("query", query, "variables", variables), Map.of());
		if (body == null || body.path("errors").isArray() && !body.path("errors").isEmpty()) {
			throw new ConnectorException("AniList error: " + (body == null ? "not found" : body.path("errors").toString()),
					false);
		}
		return body.path("data");
	}

	private static List<Integer> ids(Collection<String> externalIds) {
		return externalIds.stream()
			.filter(id -> id != null && id.matches("\\d{1,9}"))
			.distinct()
			.map(Integer::valueOf)
			.toList();
	}

	private static List<List<Integer>> chunks(List<Integer> ids) {
		List<List<Integer>> chunks = new ArrayList<>();
		for (int i = 0; i < ids.size(); i += PAGE) {
			chunks.add(ids.subList(i, Math.min(ids.size(), i + PAGE)));
		}
		return chunks;
	}

}
