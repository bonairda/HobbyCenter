package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.hobbycenter.integration.internal.CatalogConnector.ConnectorException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Películas y series de Trakt: lo visto, las notas y la lista para ver de un perfil público. */
@Component
class TraktReader implements MemberListReader {

	private static final int PAGE = 500;

	private final ConnectorHttp http;

	TraktReader(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("Trakt", props.trakt(), props.userAgent(), json, clock);
	}

	@Override
	public String code() {
		return "TRAKT";
	}

	@Override
	public String name() {
		return "Trakt";
	}

	@Override
	public String catalog() {
		return TmdbConnector.CODE;
	}

	@Override
	public boolean needsKey() {
		return true;
	}

	@Override
	public void testKey(String key) {
		http.get("/movies/trending?limit=1", auth(key));
	}

	@Override
	public List<Entry> read(String username, String key) {
		String user = "/users/" + encode(username);
		List<Entry> out = new ArrayList<>();
		for (boolean series : List.of(false, true)) {
			String one = series ? "show" : "movie";
			String many = one + "s";
			Map<String, Integer> ratings = new HashMap<>();
			for (JsonNode r : all(user + "/ratings/" + many, one, key)) {
				ratings.put(id(r.path(one)), r.path("rating").asInt(0));
			}
			Set<String> seen = new HashSet<>();
			for (JsonNode w : all(user + "/watched/" + many + (series ? "?extended=full" : ""), one, key)) {
				JsonNode media = w.path(one);
				seen.add(id(media));
				int episodes = episodes(w);
				int aired = media.path("aired_episodes").asInt(0);
				boolean done = !series || (aired > 0 && episodes >= aired);
				out.add(entry(series, media, done ? "COMPLETED" : "IN_PROGRESS", ratings,
						episodes > 0 ? Integer.valueOf(episodes) : null,
						done ? ConnectorHttp.day(text(w.path("last_watched_at"))) : null));
			}
			for (JsonNode p : all(user + "/watchlist/" + many, one, key)) {
				if (seen.add(id(p.path(one)))) {
					out.add(entry(series, p.path(one), "PLANNED", ratings, null, null));
				}
			}
		}
		return out;
	}

	private static Entry entry(boolean series, JsonNode media, String status,
			Map<String, Integer> ratings, Integer progress, LocalDate finished) {
		String tmdb = text(media.path("ids").path("tmdb"));
		Integer rating = ratings.get(id(media));
		return new Entry(series, tmdb.isEmpty() ? null : (series ? "tv:" : "movie:") + tmdb, text(media.path("title")),
				status, rating != null && rating > 0 ? rating : null, progress, null, finished, null);
	}

	private static String id(JsonNode media) {
		return text(media.path("ids").path("trakt"));
	}

	/** Episodios distintos vistos (sin los especiales, que van en la temporada 0). */
	private static int episodes(JsonNode watched) {
		int n = 0;
		for (JsonNode season : watched.path("seasons")) {
			if (season.path("number").asInt(0) > 0) {
				n += season.path("episodes").size();
			}
		}
		return n;
	}

	/** Todas las páginas, sin repetidos; para también si una no trae nada nuevo (hay listas sin dividir). */
	private List<JsonNode> all(String path, String one, String key) {
		List<JsonNode> out = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		for (int page = 1; page <= 40; page++) {
			JsonNode rows;
			try {
				rows = http.get(path + (path.contains("?") ? "&" : "?") + "page=" + page + "&limit=" + PAGE, auth(key));
			}
			catch (ConnectorException ex) {
				// 401: perfil privado (una clave que no vale responde 403)
				if (ex.status() == 401) {
					throw new ListNotFound();
				}
				throw ex;
			}
			if (rows == null) {
				throw new ListNotFound();
			}
			boolean added = false;
			for (JsonNode r : rows) {
				if (seen.add(id(r.path(one)))) {
					out.add(r);
					added = true;
				}
			}
			if (!added || rows.size() < PAGE) {
				break;
			}
		}
		return out;
	}

	private static Map<String, String> auth(String key) {
		return Map.of("trakt-api-version", "2", "trakt-api-key", key);
	}

}
