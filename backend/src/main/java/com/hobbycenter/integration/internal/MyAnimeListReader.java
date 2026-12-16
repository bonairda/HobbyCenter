package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.hobbycenter.integration.internal.CatalogConnector.ConnectorException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lista de MyAnimeList con su API oficial: las listas públicas solo piden el «Client ID» de la
 * aplicación. El catálogo es el de AniList, que conoce el número de MyAnimeList de cada obra.
 */
@Component
class MyAnimeListReader implements MemberListReader {

	private static final int PAGE = 1000;

	private static final Map<String, String> STATUS = Map.of("watching", "IN_PROGRESS", "reading", "IN_PROGRESS",
			"completed", "COMPLETED", "on_hold", "ON_HOLD", "dropped", "DROPPED", "plan_to_watch",
			"PLANNED", "plan_to_read", "PLANNED");

	private final ConnectorHttp http;

	private final AniListConnector anilist;

	MyAnimeListReader(IntegrationProperties props, JsonMapper json, Clock clock, AniListConnector anilist) {
		this.http = new ConnectorHttp("MyAnimeList", props.myanimelist(), props.userAgent(), json, clock);
		this.anilist = anilist;
	}

	@Override
	public String code() {
		return "MYANIMELIST";
	}

	@Override
	public String name() {
		return "MyAnimeList";
	}

	@Override
	public String catalog() {
		return AniListConnector.CODE;
	}

	@Override
	public boolean needsKey() {
		return true;
	}

	@Override
	public void testKey(String key) {
		http.get("/anime/1?fields=id", auth(key));
	}

	@Override
	public List<Entry> read(String username, String key) {
		List<Entry> out = new ArrayList<>();
		for (String kind : List.of("anime", "manga")) {
			boolean manga = kind.equals("manga");
			List<JsonNode> rows = rows(username, kind, key);
			Map<String, String> ids = anilist
				.byMyAnimeListIds(rows.stream().map(r -> text(r.path("node").path("id"))).toList(), manga);
			for (JsonNode r : rows) {
				JsonNode s = r.path("list_status");
				String status = text(s.path("status"));
				int score = s.path("score").asInt(0);
				int progress = s.path(manga ? "num_chapters_read" : "num_episodes_watched").asInt(0);
				out.add(new Entry(manga, ids.get(text(r.path("node").path("id"))), text(r.path("node").path("title")),
						STATUS.get(status), score > 0 ? Integer.valueOf(score) : null,
						progress > 0 ? Integer.valueOf(progress) : null, ConnectorHttp.day(text(s.path("start_date"))),
						ConnectorHttp.day(text(s.path("finish_date"))), blankToNull(text(s.path("comments")))));
			}
		}
		return out;
	}

	private List<JsonNode> rows(String username, String kind, String key) {
		List<JsonNode> rows = new ArrayList<>();
		for (int offset = 0; offset < 20 * PAGE; offset += PAGE) {
			JsonNode page;
			try {
				page = http.get("/users/" + encode(username) + "/" + kind + "list?fields=list_status%7Bcomments%7D&limit="
						+ PAGE + "&offset=" + offset, auth(key));
			}
			catch (ConnectorException ex) {
				// 403: la persona tiene la lista en privado
				if (ex.status() == 403) {
					throw new ListNotFound();
				}
				throw ex;
			}
			if (page == null) {
				throw new ListNotFound();
			}
			page.path("data").forEach(rows::add);
			if (text(page.path("paging").path("next")).isEmpty()) {
				break;
			}
		}
		return rows;
	}

	private static Map<String, String> auth(String key) {
		return Map.of("X-MAL-CLIENT-ID", key);
	}

}
