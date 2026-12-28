package com.hobbycenter.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.hobbycenter.integration.internal.CatalogConnector.ExternalHit;
import com.hobbycenter.integration.internal.CatalogConnector.PrintRef;
import com.hobbycenter.integration.internal.IntegrationProperties.Provider;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

/** Orden del catálogo, búsqueda por el pie de la carta y fallos pasajeros en TCGdex (ADR-131). */
class TcgdexConnectorTests {

	private static final Map<String, String> REPLIES = Map.of("/en/series/tcgp", "{'sets':[{'id':'A1'}]}",
			"/en/sets?sort:field=releaseDate&sort:order=DESC", """
					[{'id':'new1','name':'Nueva','cardCount':{'official':1}},
					 {'id':'A1','name':'Genetic Apex','cardCount':{'official':226}},
					 {'id':'tk-ex','name':'Trainer Kit','cardCount':{'official':10}},
					 {'id':'gym2','name':'Gym Challenge','cardCount':{'official':132}}]""",
			"/en/cards", """
					[{'id':'gym2-002','localId':'002','name':'Charizard','image':'http://img/a'},
					 {'id':'A1-036','localId':'036','name':'Charizard','image':'http://img/b'},
					 {'id':'new1-1','localId':'1','name':'Sin imagen'},
					 {'id':'exu-!','localId':'!','name':'Unown','image':'http://img/c'},
					 {'id':'tk-ex-1','localId':'1','name':'Bagon','image':'http://img/d'}]""",
			"/en/sets/gym2", """
					{'id':'gym2','name':'Gym Challenge','releaseDate':'2000-10-16','abbreviation':{'official':'G2'},
					 'cards':[{'id':'gym2-002','localId':'002'}]}""",
			"/en/sets/new1", "{'id':'new1','name':'Nueva','releaseDate':'2026-12-01','cards':[]}",
			"/en/sets?abbreviation.official=eq:G2", "[{'id':'gym2'}]", "/en/cards/gym2-002",
			"{'id':'gym2-002','localId':'002','name':'Dark Charizard','image':'http://img/a','category':'Pokemon',"
					+ "'types':['Fire'],'set':{'id':'gym2','name':'Gym Challenge'}}",
			"/en/cards/mep-103", """
					{'id':'mep-103','localId':'103','name':'Zeraora','set':{'id':'mep'},'variants_detailed':
					 [{'type':'normal'},{'type':'holo','thirdParty':{'cardmarket':895614,'tcgplayer':713285}}]}""",
			"/en/cards/mep-117", "{'id':'mep-117','localId':'117','name':'Kyogre','set':{'id':'mep'},'variants_detailed':[{}]}");

	/** Si no es null, la lista de cartas de esta prueba. */
	private String cards;

	private final AtomicInteger failures = new AtomicInteger();

	private HttpServer server;

	private TcgdexConnector tcgdex;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", ex -> {
			String path = URLDecoder.decode(ex.getRequestURI().toString(), StandardCharsets.UTF_8);
			String body = cards != null && path.equals("/en/cards") ? cards : REPLIES.get(path);
			int status = failures.getAndDecrement() > 0 ? 500 : body == null ? 404 : 200;
			byte[] bytes = (status == 200 ? body.replace('\'', '"') : "{}").getBytes(StandardCharsets.UTF_8);
			ex.sendResponseHeaders(status, bytes.length);
			ex.getResponseBody().write(bytes);
			ex.close();
		});
		server.start();
		Provider none = new Provider(null, null, null, null);
		Provider fake = new Provider("http://127.0.0.1:" + server.getAddress().getPort(), "http://img/", Duration.ZERO, null);
		tcgdex = new TcgdexConnector(
				new IntegrationProperties(null, null, none, none, none, none, none, fake, none, none, none, none, none, none, none, none, none, none, 4, 20, "test", true),
				JsonMapper.builder().build(), Clock.systemUTC());
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	@Test
	void listsPaperCardsNewestFirstAndWithoutImageLast() {
		assertThat(tcgdex.popular(Map.of(), 100)).containsExactly("tk-ex-1", "gym2-002", "new1-1");
		assertThat(tcgdex.popular(Map.of(), 1)).containsExactly("tk-ex-1");
	}

	@Test
	void findsAPrintBySetCodeOrByTotal() {
		assertThat(tcgdex.searchPrint(Map.of(), new PrintRef(null, "G2", "2", null, null), 5))
			.extracting(ExternalHit::externalId)
			.containsExactly("gym2-002");
		assertThat(tcgdex.searchPrint(Map.of(), new PrintRef(null, null, "2", 132, null), 5))
			.extracting(ExternalHit::externalId, ExternalHit::year)
			.containsExactly(org.assertj.core.groups.Tuple.tuple("gym2-002", 2000));
		assertThat(tcgdex.searchPrint(Map.of(), new PrintRef(null, "G2", "99", null, null), 5)).isEmpty();
	}

	@Test
	void onlyRecentSetsAreCheckedForChanges() {
		assertThat(tcgdex.changedSince(Map.of(), List.of("gym2-002", "new1-1"), Instant.parse("2026-12-16T00:00:00Z")))
			.containsExactly("new1-1");
	}

	/** Con el catálogo entero llegan las que salen; con una parte, no (ADR-354). */
	@Test
	void newCardsArriveOnlyWithTheWholeCatalog() {
		Instant since = Instant.parse("2026-12-16T00:00:00Z");
		List<String> whole = java.util.stream.IntStream.range(1, 5).mapToObj(n -> "gym2-" + n).toList();
		cards = "[{'id':'gym2-1','image':'http://img/1'},{'id':'gym2-2','image':'http://img/2'},"
				+ "{'id':'gym2-3','image':'http://img/3'},{'id':'gym2-4'},{'id':'gym2-5'}]";
		assertThat(tcgdex.changedSince(Map.of(), whole, since)).containsExactly("gym2-4", "gym2-5");
		assertThat(tcgdex.changedSince(Map.of(), List.of("gym2-1", "gym2-4"), since)).containsExactly("gym2-4");
	}

	/** Sin imagen en TCGdex ni en la otra web, la de TCGplayer (ADR-354). */
	@Test
	void promosWithoutPictureUseTheOneFromTcgplayer() {
		assertThat(tcgdex.fetch(Map.of(), Map.of(), List.of("mep-103", "mep-117")))
			.extracting(CatalogConnector.ExternalRecord::coverUrl)
			.containsExactly("https://tcgplayer-cdn.tcgplayer.com/product/713285_in_1000x1000.jpg", null);
	}

	/** Los datos de los filtros del catálogo (ADR-139). */
	@Test
	void bringsTheDataOfTheCatalogFilters() {
		Map<String, Object> attributes = tcgdex.fetch(Map.of(), Map.of(), List.of("gym2-002")).getFirst().attributes();
		assertThat(attributes).containsEntry("year", "2000")
			.containsEntry("set", "Gym Challenge")
			.containsEntry("category", List.of("POKEMON"))
			.containsEntry("pokemon", List.of("Charizard"))
			.containsEntry("pokemonTypes", List.of("FIRE"));
	}

	@Test
	void aPassingFailureIsRetried() {
		failures.set(1);
		assertThat(tcgdex.popular(Map.of(), 100)).hasSize(3);
	}

	/** Las imágenes que TCGdex no tiene, en la otra web, con sus nombres (ADR-188). */
	@Test
	void missingPicturesComeFromTheOtherSource() {
		String host = "https://images.pokemontcg.io/";
		assertThat(PokemonImages.url("ecard3-H01")).isEqualTo(host + "ecard3/H1_hires.png");
		assertThat(PokemonImages.url("swsh4.5sv-SV001")).isEqualTo(host + "swsh45sv/SV001_hires.png");
		assertThat(PokemonImages.url("cel25cc-CC003")).isEqualTo(host + "cel25c/15_A_hires.png");
		assertThat(PokemonImages.url("tk-ex-latia-1")).isEqualTo(host + "tk1a/1_hires.png");
		assertThat(PokemonImages.url("svp-085")).isEqualTo(host + "svp/85_hires.png");
		assertThat(PokemonImages.url("ecard2-103a")).isNull();
		assertThat(PokemonImages.url("svp-207")).isEqualTo(host + "svp/207_hires.png");
		assertThat(PokemonImages.url("svp-204")).isNull();
		assertThat(PokemonImages.url("sv01-1")).isNull();
	}

	@Test
	void otherNamesLeaveOutTheTitleAndOtherAlphabets() {
		assertThat(ConnectorHttp.aliases("Attack on Titan",
				List.of("Shingeki no Kyojin", "attack on titan", "Ataque a los titanes", "進撃の巨人", "AoT", "AOT", "")))
			.isEqualTo("Shingeki no Kyojin · Ataque a los titanes · AoT");
		assertThat(ConnectorHttp.aliases("X", List.of("x"))).isNull();
	}

}
