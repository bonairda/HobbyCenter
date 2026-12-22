package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.mapValues;
import static com.hobbycenter.integration.internal.ConnectorHttp.stringOf;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conector TMDB (películas y series; token de lectura de la API v4 gratuito). Los ids de
 * películas y series se solapan, así que el id externo lleva el tipo:
 * {@code movie:603}, {@code tv:1396}. Las series van al tipo {@code seriesType} del
 * mapping; textos en el idioma {@code language} (p.ej. {@code es-ES}). TMDB solo
 * guarda 14 días de cambios, así que la sincronización incremental refresca todos los
 * importados (la huella evita reescribir lo que no cambió).
 */
@Component
class TmdbConnector implements CatalogConnector {

	static final String CODE = "TMDB";

	private final ConnectorHttp http;

	TmdbConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("TMDB", props.tmdb(), props.userAgent(), json, clock);
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public List<String> credentialKeys() {
		return List.of("accessToken");
	}

	@Override
	public void test(Map<String, String> credentials) {
		http.get("/configuration", auth(credentials));
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		String clean = cleanQuery(q);
		if (clean.isEmpty()) {
			return List.of();
		}
		JsonNode result = http.get("/search/multi?include_adult=false&language=" + language(mapping) + "&query="
				+ encode(clean), auth(credentials));
		List<ExternalHit> hits = new ArrayList<>();
		if (result == null) {
			return hits;
		}
		for (JsonNode r : result.path("results")) {
			String kind = text(r.path("media_type"));
			if ((kind.equals("movie") || kind.equals("tv")) && hits.size() < Math.clamp(limit, 1, 50)) {
				LocalDate date = date(text(r.path(kind.equals("movie") ? "release_date" : "first_air_date")));
				hits.add(new ExternalHit(kind + ":" + text(r.path("id")), name(r, kind), date == null ? null : date.getYear(),
						image(r.path("poster_path"), "w342"), List.of(kind.equals("movie") ? "Movie" : "TV")));
			}
		}
		return hits;
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		List<ExternalRecord> records = new ArrayList<>();
		for (String id : ids(externalIds)) {
			String kind = id.substring(0, id.indexOf(':'));
			JsonNode r = http.get("/" + kind + "/" + id.substring(kind.length() + 1) + "?append_to_response=credits,translations&language="
					+ language(mapping), auth(credentials));
			if (r != null) {
				records.add(toRecord(id, kind, r, mapping));
			}
		}
		return records;
	}

	/** Alterna películas y series populares. */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		List<String> ids = new ArrayList<>();
		for (int page = 1; ids.size() < limit && page <= 500; page++) {
			boolean any = false;
			for (String kind : List.of("movie", "tv")) {
				JsonNode result = http.get("/" + kind + "/popular?page=" + page, auth(credentials));
				if (result == null) {
					continue;
				}
				for (JsonNode r : result.path("results")) {
					any = true;
					if (ids.size() < limit) {
						ids.add(kind + ":" + text(r.path("id")));
					}
				}
			}
			if (!any) {
				break;
			}
		}
		return ids;
	}

	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		return ids(externalIds);
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	private ExternalRecord toRecord(String id, String kind, JsonNode r, Map<String, Object> mapping) {
		boolean tv = kind.equals("tv");
		Map<String, Object> attributes = new LinkedHashMap<>();
		List<String> genres = new ArrayList<>();
		r.path("genres").forEach(g -> genres.add(text(g.path("id"))));
		attributes.put("genres", mapValues(genres, mapping, "genres"));
		attributes.put("originalTitle", cut(blankToNull(text(r.path(tv ? "original_name" : "original_title"))), 300));
		if (r.path("vote_count").asInt(0) > 0 && r.hasNonNull("vote_average")) {
			attributes.put("rating", BigDecimal.valueOf(r.path("vote_average").asDouble() * 10)
				.setScale(0, RoundingMode.HALF_UP)
				.intValue());
		}
		// Para los filtros (ADR-231)
		List<String> cast = new ArrayList<>();
		r.path("credits").path("cast").forEach(a -> cast.add(text(a.path("name"))));
		attributes.put("cast", CardTraits.values(cast, 120, 8));
		List<String> countries = new ArrayList<>();
		r.path("origin_country").forEach(x -> countries.add(text(x)));
		if (countries.isEmpty()) {
			r.path("production_countries").forEach(x -> countries.add(text(x.path("iso_3166_1"))));
		}
		attributes.put("countries", mapValues(countries, mapping, "countries"));
		attributes.put("language", mapValues(List.of(text(r.path("original_language"))), mapping, "languages")
			.stream()
			.findFirst()
			.orElse(null));
		if (tv) {
			putInt(attributes, "seasons", r.path("number_of_seasons"));
			putInt(attributes, "episodes", r.path("number_of_episodes"));
			attributes.put("status", mapValues(List.of(text(r.path("status"))), mapping, "seriesStatus")
				.stream()
				.findFirst()
				.orElse(null));
			attributes.put("creator", cut(blankToNull(text(r.path("created_by").path(0).path("name"))), 200));
			attributes.put("network", cut(blankToNull(text(r.path("networks").path(0).path("name"))), 200));
		}
		else {
			putInt(attributes, "runtime", r.path("runtime"));
			attributes.put("director", cut(director(r), 200));
			attributes.put("saga", cut(blankToNull(text(r.path("belongs_to_collection").path("name"))), 200));
		}
		String backdrop = image(r.path("backdrop_path"), "w1280");
		String homepage = blankToNull(text(r.path("homepage")));
		return new ExternalRecord(id, homepage != null && homepage.length() <= 500 ? homepage
				: "https://www.themoviedb.org/" + kind + "/" + text(r.path("id")), null,
				tv ? stringOf(mapping.get("seriesType")) : null, null, name(r, kind), blankToNull(text(r.path("overview"))),
				date(text(r.path(tv ? "first_air_date" : "release_date"))), attributes, image(r.path("poster_path"), "w780"),
				backdrop == null ? List.of() : List.of(backdrop), titles(r, kind, language(mapping)),
				overviews(r, language(mapping)));
	}

	/** Sinopsis en español e inglés: la del idioma pedido y las de las traducciones de TMDB. */
	private static Map<String, String> overviews(JsonNode r, String requested) {
		Map<String, String> overviews = new LinkedHashMap<>();
		for (String lang : List.of("es", "en")) {
			String preferredRegion = lang.equals("es") ? "ES" : "US";
			String best = null;
			for (JsonNode t : r.path("translations").path("translations")) {
				if (!lang.equals(text(t.path("iso_639_1")))) {
					continue;
				}
				String value = blankToNull(text(t.path("data").path("overview")));
				if (value != null && (best == null || preferredRegion.equals(text(t.path("iso_3166_1"))))) {
					best = value;
				}
			}
			if (best == null && requested.startsWith(lang)) {
				best = blankToNull(text(r.path("overview")));
			}
			if (best != null) {
				overviews.put(lang, cut(best, 10_000));
			}
		}
		return overviews;
	}

	/**
	 * Títulos en español e inglés: el del idioma pedido y los de las traducciones de TMDB
	 * (prefiriendo España y Estados Unidos); si falta el inglés y la obra es inglesa, el
	 * título original.
	 */
	private static Map<String, String> titles(JsonNode r, String kind, String requested) {
		Map<String, String> titles = new LinkedHashMap<>();
		String field = kind.equals("movie") ? "title" : "name";
		for (String lang : List.of("es", "en")) {
			String preferredRegion = lang.equals("es") ? "ES" : "US";
			String best = null;
			for (JsonNode t : r.path("translations").path("translations")) {
				if (!lang.equals(text(t.path("iso_639_1")))) {
					continue;
				}
				String value = blankToNull(text(t.path("data").path(field)));
				if (value != null && (best == null || preferredRegion.equals(text(t.path("iso_3166_1"))))) {
					best = value;
				}
			}
			if (best == null && requested.startsWith(lang)) {
				best = blankToNull(name(r, kind));
			}
			if (best == null && lang.equals(text(r.path("original_language")))) {
				best = blankToNull(text(r.path(kind.equals("movie") ? "original_title" : "original_name")));
			}
			if (best != null) {
				titles.put(lang, cut(best, 300));
			}
		}
		return titles;
	}

	private static String director(JsonNode r) {
		for (JsonNode c : r.path("credits").path("crew")) {
			if ("Director".equals(text(c.path("job")))) {
				return blankToNull(text(c.path("name")));
			}
		}
		return null;
	}

	private static String name(JsonNode r, String kind) {
		return text(r.path(kind.equals("movie") ? "title" : "name"));
	}

	private String image(JsonNode path, String size) {
		String p = text(path);
		return p.matches("/[A-Za-z0-9_.-]+") ? http.images() + "/" + size + p : null;
	}

	private static void putInt(Map<String, Object> attributes, String key, JsonNode n) {
		if (n.isInt() && n.asInt() > 0) {
			attributes.put(key, n.asInt());
		}
	}

	private static String language(Map<String, Object> mapping) {
		String lang = stringOf(mapping.get("language"));
		return lang != null && lang.matches("[a-z]{2}(-[A-Z]{2})?") ? lang : "es-ES";
	}

	private static Map<String, String> auth(Map<String, String> credentials) {
		String token = credentials.getOrDefault("accessToken", "");
		if (token.isBlank()) {
			throw new ConnectorException("Missing accessToken", true);
		}
		return Map.of("Authorization", "Bearer " + token);
	}

	private static List<String> ids(Collection<String> externalIds) {
		return externalIds.stream().filter(id -> id != null && id.matches("(movie|tv):\\d{1,10}")).distinct().toList();
	}

	private static LocalDate date(String s) {
		try {
			return s.isBlank() ? null : LocalDate.parse(s);
		}
		catch (DateTimeParseException ex) {
			return null;
		}
	}

}
