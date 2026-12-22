package com.hobbycenter.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.hobbycenter.integration.internal.CatalogConnector.ExternalRecord;
import com.hobbycenter.integration.internal.IntegrationProperties.Provider;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Manhwa y manhua que AniList no da entre los mangas más populares, y el origen de cada obra (ADR-138). */
class AniListConnectorTests {

	private final JsonMapper json = JsonMapper.builder().build();

	private final AtomicInteger byCountry = new AtomicInteger();

	private HttpServer server;

	private AniListConnector anilist;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", ex -> {
			JsonNode request = json.readTree(ex.getRequestBody().readAllBytes());
			String media = media(request.path("query").asString(), request.path("variables"));
			byte[] bytes = ("{\"data\":{\"Page\":{\"media\":[" + media.replace('\'', '"') + "]}}}")
				.getBytes(StandardCharsets.UTF_8);
			ex.sendResponseHeaders(200, bytes.length);
			ex.getResponseBody().write(bytes);
			ex.close();
		});
		server.start();
		Provider none = new Provider(null, null, null, null);
		Provider fake = new Provider("http://127.0.0.1:" + server.getAddress().getPort(), "", Duration.ZERO, null);
		anilist = new AniListConnector(
				new IntegrationProperties(null, null, fake, none, none, none, none, none, none, none, none, none, none, none, none, none, none, none, 4, 20, "test", true),
				json, Clock.systemUTC());
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	/** Un anime por página hasta la 2; un manga en cada una de las 100; y lo de cada país, en la primera. */
	private String media(String query, JsonNode variables) {
		int page = variables.path("p").asInt();
		if (query.contains("id_in")) {
			return List.of("JP", "KR", "CN", "TW", "US")
				.stream()
				.map(c -> "{'id':'" + c + "','type':'MANGA','countryOfOrigin':'" + c + "','title':{'romaji':'" + c + "'}}")
				.reduce((a, b) -> a + "," + b)
				.orElseThrow();
		}
		if (query.contains("countryOfOrigin")) {
			byCountry.incrementAndGet();
			assertThat(variables.path("below").asInt()).as("incluye los empatados con el último manga").isEqualTo(901);
			if (page > 1) {
				return "";
			}
			return query.contains("KR") ? "{'id':'m100','popularity':900},{'id':'kr1','popularity':800},{'id':'kr2','popularity':60}"
					: query.contains("CN") ? "{'id':'cn1','popularity':700}" : "";
		}
		if (query.contains("ANIME")) {
			return page <= 2 ? "{'id':'a" + page + "','popularity':5000}" : "";
		}
		return "{'id':'m" + page + "','popularity':" + (1000 - page) + "}";
	}

	@Test
	void everythingIncludesTheManhwaBelowTheMostPopularManga() {
		List<String> ids = anilist.popular(Map.of(), 200_000);
		assertThat(ids).hasSize(105).doesNotHaveDuplicates();
		assertThat(ids).startsWith("a1", "m1", "a2", "m2", "m3").endsWith("m100", "kr1", "cn1", "kr2");
	}

	@Test
	void aShortListDoesNotAskByCountry() {
		assertThat(anilist.popular(Map.of(), 3)).containsExactly("a1", "m1", "a2");
		assertThat(byCountry).hasValue(0);
	}

	@Test
	void eachWorkSaysItsOrigin() {
		assertThat(anilist.fetch(Map.of(), Map.of("mangaType", "MANGA"), List.of("1")))
			.extracting(ExternalRecord::externalId, r -> r.attributes().get("origin"))
			.containsExactly(org.assertj.core.groups.Tuple.tuple("JP", "MANGA"),
					org.assertj.core.groups.Tuple.tuple("KR", "MANHWA"), org.assertj.core.groups.Tuple.tuple("CN", "MANHUA"),
					org.assertj.core.groups.Tuple.tuple("TW", "MANHUA"), org.assertj.core.groups.Tuple.tuple("US", "MANGA"));
	}

	/** ADR-160: precuela, secuela, obra original, adaptación y OVA, en las relaciones del catálogo. */
	@Test
	void relationsBecomeItemRelations() {
		tools.jackson.databind.JsonNode media = tools.jackson.databind.json.JsonMapper.builder().build().readTree("""
				{"relations":{"edges":[
				  {"relationType":"PREQUEL","node":{"id":1}},
				  {"relationType":"SEQUEL","node":{"id":2}},
				  {"relationType":"SOURCE","node":{"id":3}},
				  {"relationType":"ADAPTATION","node":{"id":4}},
				  {"relationType":"SIDE_STORY","node":{"id":5}},
				  {"relationType":"CHARACTER","node":{"id":6}},
				  {"relationType":"PREQUEL","node":{}}]}}
				""");
		assertThat(AniListConnector.related(media)).containsExactly(Map.entry("1", "SEQUEL_OF"),
				Map.entry("2", "<SEQUEL_OF"), Map.entry("3", "ADAPTATION_OF"), Map.entry("4", "<ADAPTATION_OF"),
				Map.entry("5", "<SIDE_STORY_OF"));
		assertThat(AniListConnector.related(tools.jackson.databind.json.JsonMapper.builder().build().readTree("{}")))
			.isNull();
	}

}
