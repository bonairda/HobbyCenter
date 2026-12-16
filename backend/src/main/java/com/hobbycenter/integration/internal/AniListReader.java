package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;

/** Lista de anime y manga de AniList (pública, sin clave). */
@Component
class AniListReader implements MemberListReader {

	private static final Map<String, String> STATUS = Map.of("CURRENT", "IN_PROGRESS", "REPEATING", "IN_PROGRESS",
			"COMPLETED", "COMPLETED", "PAUSED", "ON_HOLD", "DROPPED", "DROPPED", "PLANNING",
			"PLANNED");

	private final AniListConnector anilist;

	AniListReader(AniListConnector anilist) {
		this.anilist = anilist;
	}

	@Override
	public String code() {
		return "ANILIST";
	}

	@Override
	public String name() {
		return "AniList";
	}

	@Override
	public String catalog() {
		return AniListConnector.CODE;
	}

	@Override
	public List<Entry> read(String username, String key) {
		List<Entry> out = new ArrayList<>();
		for (String type : List.of("ANIME", "MANGA")) {
			// Una obra puede estar también en listas propias de la persona
			Set<String> seen = new HashSet<>();
			JsonNode page;
			int chunk = 1;
			do {
				page = anilist.memberList(username, type, chunk++);
				for (JsonNode list : page.path("lists")) {
					for (JsonNode e : list.path("entries")) {
						JsonNode media = e.path("media");
						if (!media.path("isAdult").asBoolean(false) && seen.add(text(media.path("id")))) {
							out.add(entry(e, media, type.equals("MANGA")));
						}
					}
				}
			}
			while (page.path("hasNextChunk").asBoolean(false) && chunk <= 40);
		}
		return out;
	}

	private static Entry entry(JsonNode e, JsonNode media, boolean manga) {
		int score = e.path("score").asInt(0);
		int progress = e.path("progress").asInt(0);
		String status = text(e.path("status"));
		return new Entry(manga, text(media.path("id")), AniListConnector.title(media),
				STATUS.get(status), score > 0 ? Integer.valueOf(Math.min(score, 10)) : null,
				progress > 0 ? Integer.valueOf(progress) : null, AniListConnector.fullDate(e.path("startedAt")),
				AniListConnector.fullDate(e.path("completedAt")), blankToNull(text(e.path("notes"))));
	}

}
