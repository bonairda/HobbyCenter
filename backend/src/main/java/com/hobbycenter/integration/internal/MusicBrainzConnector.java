package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.hobbycenter.content.ItemImporter.ImportedEdition;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Discos (ADR-234; sin credenciales). Cada item es un «release group» de MusicBrainz: el disco, con
 * todas sus ediciones (vinilo, CD, casete…). El orden de popularidad son las escuchas de ListenBrainz
 * y las portadas, de Cover Art Archive. Los datos de las tres son abiertos (CC0).
 */
@Component
class MusicBrainzConnector implements CatalogConnector {

	static final String CODE = "MUSICBRAINZ";

	private static final String MBID = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";

	private static final String ALBUMS = "(primarytype:album OR primarytype:ep)";

	/** ListenBrainz solo deja ver los mil primeros de cada lista. */
	private static final int TOP = 1000;

	private static final int PAGE = 100;

	/** Artistas en español que se miran además de los más escuchados del mundo, donde casi no hay. */
	private static final int SPANISH_ARTISTS = 300;

	private static final List<String> SPAIN = List.of("ES");

	private static final List<String> LATIN_AMERICA = List.of("MX", "AR", "CO", "CL", "PR", "UY", "VE", "PE", "CU", "DO");

	/** Una búsqueda solo enseña sus primeros 500 resultados: se parte por país y por cuándo empezaron. */
	private static final int SEARCH_MAX = 500;

	private static final List<String> ERAS = List.of("begin:[1900 TO 1964]", "begin:[1965 TO 1979]", "begin:[1980 TO 1989]",
			"begin:[1990 TO 1999]", "begin:[2000 TO 2099]", "NOT begin:[1900 TO 2099] AND type:group",
			"NOT begin:[1900 TO 2099] AND NOT type:group");

	/** Discos que se cogen de cada artista, los más escuchados. */
	private static final int PER_ARTIST = 12;

	private static final int POPULARITY_BATCH = 500;

	private static final int NEW_ALBUMS = 300;

	private static final int MAX_EDITIONS = 30;

	private static final int MAX_CODES = 100;

	private final ConnectorHttp http;

	private final ConnectorHttp listens;

	MusicBrainzConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("MusicBrainz", props.musicbrainz(), props.userAgent(), json, clock).waitingWhenBusy();
		this.listens = new ConnectorHttp("ListenBrainz", props.listenbrainz(), props.userAgent(), json, clock);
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
		http.get("/release-group?fmt=json&limit=1&query=" + encode("abbey road"), Map.of());
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		// Lo que se escribe suele llevar título y artista: cada palabra puede estar en cualquiera de los dos
		String words = java.util.Arrays.stream(cleanQuery(q).split("[^\\p{L}\\p{N}]+"))
			.filter(w -> !w.isBlank())
			.map(w -> w.toLowerCase(Locale.ROOT))
			.map(w -> "(releasegroup:" + w + " OR artist:" + w + ")")
			.collect(Collectors.joining(" AND "));
		if (words.isEmpty()) {
			return List.of();
		}
		JsonNode result = http.get("/release-group?fmt=json&limit=" + Math.clamp(limit, 1, 50) + "&query="
				+ encode(words + " AND " + ALBUMS), Map.of());
		List<ExternalHit> hits = new ArrayList<>();
		for (JsonNode g : result == null ? List.<JsonNode>of() : result.path("release-groups")) {
			String id = text(g.path("id"));
			if (id.matches(MBID)) {
				String year = year(text(g.path("first-release-date")));
				hits.add(new ExternalHit(id, text(g.path("title")), year == null ? null : Integer.valueOf(year),
						cover(id, 250), List.of(credit(g.path("artist-credit")))));
			}
		}
		return hits;
	}

	/** Una petición por disco: trae el disco, sus artistas y sus ediciones de una vez. */
	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		List<ExternalRecord> records = new ArrayList<>();
		for (String id : externalIds.stream().filter(i -> i != null && i.matches(MBID)).distinct().toList()) {
			JsonNode result = http.get("/release?fmt=json&limit=" + PAGE
					+ "&inc=media+labels+release-groups+artist-credits+genres&release-group=" + id, Map.of());
			if (result != null && !result.path("releases").isEmpty()) {
				ExternalRecord record = toRecord(id, result.path("releases"), mapping);
				if (record != null) {
					records.add(record);
				}
			}
		}
		return records;
	}

	/**
	 * Los más escuchados. Más allá de los mil que da la lista, los discos de los artistas más escuchados y
	 * de los más escuchados de España y Latinoamérica, todos ordenados por sus escuchas.
	 */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		Set<String> ids = new LinkedHashSet<>(top("release-groups", "release_group_mbid", "all_time", Math.min(limit, TOP)));
		if (limit <= TOP) {
			return List.copyOf(ids);
		}
		Set<String> artists = new LinkedHashSet<>(top("artists", "artist_mbid", "all_time", TOP));
		artists.addAll(mostHeard(artistsOf(SPAIN)));
		artists.addAll(mostHeard(artistsOf(LATIN_AMERICA)));
		for (String artist : artists) {
			ids.addAll(albumsOf(artist));
		}
		Map<String, Long> heard = popularity("release-group", "release_group_mbid", ids);
		return ids.stream()
			.sorted(Comparator.comparing((String id) -> heard.getOrDefault(id, 0L)).reversed())
			.limit(limit)
			.toList();
	}

	/** Lo más escuchado este mes que aún no está: así entran las novedades. */
	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		if (externalIds.isEmpty()) {
			return List.of();
		}
		Set<String> known = new HashSet<>(externalIds);
		return top("release-groups", "release_group_mbid", "month", NEW_ALBUMS).stream()
			.filter(id -> !known.contains(id))
			.toList();
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	// --- Escuchas (ListenBrainz) ----------------------------------------------------------------

	private List<String> top(String what, String key, String range, int limit) {
		Set<String> ids = new LinkedHashSet<>();
		for (int offset = 0; offset < limit; offset += PAGE) {
			JsonNode page = listens.get("/stats/sitewide/" + what + "?range=" + range + "&count="
					+ Math.min(PAGE, limit - offset) + "&offset=" + offset, Map.of());
			JsonNode list = page == null ? null : page.path("payload").path(what.replace('-', '_'));
			if (list == null || list.isEmpty()) {
				break;
			}
			list.forEach(n -> add(ids, text(n.path(key))));
		}
		return List.copyOf(ids);
	}

	private List<String> albumsOf(String artist) {
		JsonNode all = listens.get("/popularity/top-release-groups-for-artist/" + artist, Map.of());
		Set<String> ids = new LinkedHashSet<>();
		for (JsonNode n : all == null ? List.<JsonNode>of() : all) {
			String type = text(n.path("release_group").path("type"));
			if (ids.size() < PER_ARTIST && (type.equals("Album") || type.equals("EP"))) {
				add(ids, text(n.path("release_group_mbid")));
			}
		}
		return List.copyOf(ids);
	}

	private List<String> mostHeard(List<String> artists) {
		Map<String, Long> heard = popularity("artist", "artist_mbid", artists);
		return heard.entrySet()
			.stream()
			.sorted(Map.Entry.<String, Long>comparingByValue().reversed())
			.limit(SPANISH_ARTISTS)
			.map(Map.Entry::getKey)
			.toList();
	}

	private Map<String, Long> popularity(String what, String key, Collection<String> mbids) {
		Map<String, Long> out = new HashMap<>();
		List<String> all = List.copyOf(mbids);
		for (int i = 0; i < all.size(); i += POPULARITY_BATCH) {
			JsonNode result = listens.post("/popularity/" + what,
					Map.of(key + "s", all.subList(i, Math.min(all.size(), i + POPULARITY_BATCH))), Map.of());
			for (JsonNode n : result == null ? List.<JsonNode>of() : result) {
				out.put(text(n.path(key)), n.path("total_listen_count").asLong(0));
			}
		}
		return out;
	}

	/** Los artistas de esos países con alguna etiqueta puesta: los demás no los escucha casi nadie. */
	private List<String> artistsOf(List<String> countries) {
		Set<String> ids = new LinkedHashSet<>();
		for (String country : countries) {
			for (String era : ERAS) {
				String query = encode("country:" + country + " AND tag:* AND " + era);
				int count = 1;
				for (int offset = 0; offset < Math.min(count, SEARCH_MAX); offset += PAGE) {
					JsonNode page = http.get("/artist?fmt=json&limit=" + PAGE + "&offset=" + offset + "&query=" + query, Map.of());
					count = page == null ? 0 : page.path("count").asInt(0);
					if (page != null) {
						page.path("artists").forEach(a -> add(ids, text(a.path("id"))));
					}
				}
			}
		}
		return List.copyOf(ids);
	}

	private static void add(Set<String> ids, String id) {
		if (id.matches(MBID)) {
			ids.add(id);
		}
	}

	// --- Ficha ----------------------------------------------------------------------------------

	private ExternalRecord toRecord(String id, JsonNode releases, Map<String, Object> mapping) {
		List<JsonNode> all = new ArrayList<>();
		releases.forEach(all::add);
		// Los piratas y promocionales, solo si no hay otra cosa
		List<JsonNode> official = all.stream().filter(r -> text(r.path("status")).equals("Official")).toList();
		List<JsonNode> list = (official.isEmpty() ? all : official).stream()
			.sorted(Comparator.comparing((JsonNode r) -> text(r.path("date")).isEmpty() ? "9999" : text(r.path("date"))))
			.toList();
		JsonNode group = list.get(0).path("release-group");
		String primary = text(group.path("primary-type"));
		if (!primary.equals("Album") && !primary.equals("EP")) {
			return null;
		}
		List<String> secondary = new ArrayList<>();
		group.path("secondary-types").forEach(t -> secondary.add(text(t)));
		JsonNode credits = group.path("artist-credit").isEmpty() ? list.get(0).path("artist-credit")
				: group.path("artist-credit");
		List<String> artists = new ArrayList<>();
		List<String> countries = new ArrayList<>();
		for (JsonNode c : credits) {
			artists.add(text(c.path("artist").path("name")));
			countries.add(text(c.path("artist").path("country")));
		}
		List<String> styles = styles(group.path("genres"));
		if (styles.isEmpty() && !credits.isEmpty()) {
			styles = styles(list.get(0).path("artist-credit").path(0).path("artist").path("genres"));
		}
		Map<String, Object> attributes = new LinkedHashMap<>();
		attributes.put("artists", CardTraits.values(artists, 150, 20));
		attributes.put("genres", MusicGenres.of(styles, secondary));
		attributes.put("styles", CardTraits.values(styles.stream().map(MusicBrainzConnector::capitalized).toList(), 60, 8));
		attributes.put("kind", kind(primary, secondary));
		String date = text(group.path("first-release-date"));
		attributes.put("year", year(date));
		attributes.put("countries", ConnectorHttp.mapValues(countries, mapping, "countries"));
		attributes.put("languages", ConnectorHttp.mapValues(languages(list), mapping, "languages"));
		attributes.put("labels", CardTraits.values(labels(list), 150, 5));
		attributes.put("formats", list.stream().flatMap(r -> formats(r).keySet().stream()).map(MusicBrainzConnector::family)
			.filter(java.util.Objects::nonNull).distinct().sorted().toList());
		int tracks = 0;
		for (JsonNode m : list.get(0).path("media")) {
			tracks += m.path("track-count").asInt(0);
		}
		attributes.put("tracks", tracks > 0 ? tracks : null);
		List<String> codes = list.stream().map(MusicBrainzConnector::barcode).filter(java.util.Objects::nonNull).distinct()
			.limit(MAX_CODES).toList();
		return new ExternalRecord(id, "https://musicbrainz.org/release-group/" + id, null, null, null,
				cut(text(group.path("title")), 300), null, ConnectorHttp.day(date), attributes,
				hasCover(all) ? cover(id, 500) : null, List.of(), null, null, null, codes, editions(list));
	}

	/** Los más votados, sin los que solo ha puesto alguien suelto cuando otros tienen muchos votos. */
	private static List<String> styles(JsonNode genres) {
		List<JsonNode> list = new ArrayList<>();
		genres.forEach(list::add);
		list.sort(Comparator.comparingInt((JsonNode g) -> g.path("count").asInt(0)).reversed());
		int most = list.isEmpty() ? 0 : list.get(0).path("count").asInt(0);
		return list.stream()
			.filter(g -> g.path("count").asInt(0) > 0 && g.path("count").asInt(0) * 6 >= most)
			.map(g -> text(g.path("name")))
			.limit(8)
			.toList();
	}

	private static String capitalized(String s) {
		return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);
	}

	private static String kind(String primary, List<String> secondary) {
		for (String[] k : new String[][] { { "Soundtrack", "SOUNDTRACK" }, { "Live", "LIVE" }, { "Compilation", "COMPILATION" },
				{ "Remix", "REMIX" }, { "Mixtape/Street", "MIXTAPE" }, { "DJ-mix", "REMIX" }, { "Demo", "DEMO" } }) {
			if (secondary.contains(k[0])) {
				return k[1];
			}
		}
		return primary.equals("EP") ? "EP" : "STUDIO";
	}

	/** El idioma en que está escrita la mayoría de sus ediciones (el de las canciones casi siempre). */
	private static List<String> languages(List<JsonNode> releases) {
		Map<String, Long> count = releases.stream()
			.map(r -> text(r.path("text-representation").path("language")))
			.filter(l -> !l.isEmpty())
			.collect(Collectors.groupingBy(l -> l, TreeMap::new, Collectors.counting()));
		return count.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> List.of(e.getKey())).orElse(List.of());
	}

	/** Los de la primera edición que lo dice. */
	private static List<String> labels(List<JsonNode> releases) {
		for (JsonNode r : releases) {
			List<String> names = new ArrayList<>();
			r.path("label-info").forEach(l -> names.add(text(l.path("label").path("name"))));
			names.removeIf(n -> n.isEmpty() || n.equals("[no label]"));
			if (!names.isEmpty()) {
				return names;
			}
		}
		return List.of();
	}

	/** Formato → cuántos discos lleva. */
	private static Map<String, Integer> formats(JsonNode release) {
		Map<String, Integer> out = new LinkedHashMap<>();
		release.path("media").forEach(m -> {
			String f = text(m.path("format"));
			if (!f.isEmpty()) {
				out.merge(f, 1, Integer::sum);
			}
		});
		return out;
	}

	private static String family(String format) {
		String f = format.toLowerCase(Locale.ROOT);
		return f.contains("vinyl") || f.contains("shellac") || f.contains("flexi") ? "VINYL" : f.contains("cassette") ? "CASSETTE"
				: f.contains("digital") ? "DIGITAL" : f.contains("sacd") || f.contains("hdcd") ? "SACD"
						: f.contains("minidisc") ? "MINIDISC" : f.contains("dvd") || f.contains("blu-ray") ? "VIDEO"
								: f.contains("cd") ? "CD" : null;
	}

	/** Las que se tienen en la mano: vinilos y casetes primero, luego el resto; las digitales no. */
	private static List<ImportedEdition> editions(List<JsonNode> releases) {
		Map<String, ImportedEdition> byLabel = new LinkedHashMap<>();
		for (JsonNode r : releases) {
			Map<String, Integer> formats = formats(r);
			Set<String> families = formats.keySet().stream().map(MusicBrainzConnector::family).collect(Collectors.toSet());
			if (formats.isEmpty() || families.contains(null) || families.contains("DIGITAL")) {
				continue;
			}
			String format = formats.entrySet()
				.stream()
				.map(f -> (f.getValue() > 1 ? f.getValue() + "×" : "") + f.getKey().replace("12\" Vinyl", "LP").replace("Vinyl", "vinilo"))
				.collect(Collectors.joining(" + "));
			String year = year(text(r.path("date")));
			String detail = blankToNull(text(r.path("disambiguation")));
			String label = java.util.stream.Stream
				.of(format, year, blankToNull(text(r.path("country"))), labels(List.of(r)).stream().findFirst().orElse(null),
						detail)
				.filter(java.util.Objects::nonNull)
				.collect(Collectors.joining(" · "));
			ImportedEdition edition = new ImportedEdition(cut(label, 120),
					year == null || Integer.parseInt(year) < 1800 ? null : Integer.valueOf(year), null, cut(format, 60),
					cut(detail, 60), barcode(r));
			byLabel.putIfAbsent(edition.label().toLowerCase(Locale.ROOT), edition);
		}
		return byLabel.values()
			.stream()
			.sorted(Comparator.comparing((ImportedEdition e) -> e.format().contains("LP") || e.format().contains("vinilo")
					|| e.format().contains("Cassette") ? 0 : 1))
			.limit(MAX_EDITIONS)
			.toList();
	}

	private static String barcode(JsonNode release) {
		String code = text(release.path("barcode")).replaceAll("\\D", "");
		return code.length() >= 8 && code.length() <= 14 ? code : null;
	}

	/** Si ninguna edición dice nada de portadas, se intenta igual. */
	private static boolean hasCover(List<JsonNode> releases) {
		return releases.stream().allMatch(r -> r.path("cover-art-archive").isMissingNode())
				|| releases.stream().anyMatch(r -> r.path("cover-art-archive").path("front").asBoolean(false));
	}

	private String cover(String id, int size) {
		return http.images() + "release-group/" + id + "/front-" + size;
	}

	private static String credit(JsonNode credits) {
		StringBuilder out = new StringBuilder();
		credits.forEach(c -> out.append(text(c.path("name"))).append(text(c.path("joinphrase"))));
		return out.toString().strip();
	}

	private static String year(String date) {
		return date.matches("\\d{4}.*") ? date.substring(0, 4) : null;
	}

}
