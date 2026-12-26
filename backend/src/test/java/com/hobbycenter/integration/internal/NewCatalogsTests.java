package com.hobbycenter.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import com.hobbycenter.integration.internal.CatalogConnector.ConnectorException;
import com.hobbycenter.integration.internal.CatalogConnector.ExternalHit;
import com.hobbycenter.integration.internal.CatalogConnector.ExternalRecord;
import com.hobbycenter.integration.internal.CatalogConnector.PrintRef;
import com.hobbycenter.integration.internal.TcgCsvConnector.Game;
import com.hobbycenter.shared.pricing.ExchangeRates;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

/** Juegos de cartas de TCGCSV (ADR-246), cómics de Open Library y juegos de BoardGameGeek (ADR-247). */
class NewCatalogsTests {

	private static final Map<String, String> REPLIES = Map.of("/tcg/71/groups", """
			{'results':[
			  {'groupId':1,'name':'The First Chapter','abbreviation':'1','publishedOn':'2023-08-18T00:00:00'},
			  {'groupId':2,'name':'Promo Cards','abbreviation':'1','publishedOn':'2024-01-01T00:00:00'},
			  {'groupId':9,'name':'Attack of the Vine!','abbreviation':'13','publishedOn':'2026-07-17T00:00:00'}]}""",
			"/tcg/71/9/products", """
			{'results':[
			  {'productId':52,'name':'Boo - Energetic Child (Enchanted) (Alternate Art)','imageUrl':'https://cdn/52_200w.jpg',
			   'extendedData':[{'name':'Rarity','value':'Enchanted'},{'name':'Number','value':'074/207'}]},
			  {'productId':53,'name':'Boo - Energetic Child','imageUrl':'https://cdn/53_200w.jpg','extendedData':[
			   {'name':'Rarity','value':'Super Rare'},{'name':'Number','value':'074/207'},{'name':'InkType','value':'Amethyst;Sapphire'},
			   {'name':'CardType','value':'Character'},{'name':'Cost Ink','value':'2'},{'name':'Strength','value':'3'},
			   {'name':'Willpower','value':'4'},{'name':'Classification','value':'Storyborn;Ally'},
			   {'name':'Property','value':'Monsters, Inc.'},{'name':'Description','value':'<strong>Rush</strong><br>Go'}]},
			  {'productId':54,'name':'Attack of the Vine! - Booster Box','imageUrl':'https://cdn/54_200w.jpg','extendedData':[]},
			  {'productId':55,'name':'Attack of the Vine! Booster Box Case','imageUrl':'x','extendedData':[]},
			  {'productId':56,'name':'Puzzle Insert (Top)','imageUrl':'x','extendedData':[{'name':'Rarity','value':'None'}]}]}""",
			"/tcg/71/9/prices", """
			{'results':[{'productId':53,'marketPrice':2.5,'subTypeName':'Cold Foil'},{'productId':53,'marketPrice':1.0,'subTypeName':'Normal'},
			  {'productId':54,'marketPrice':120.5,'subTypeName':'Normal'},{'productId':52,'marketPrice':90,'subTypeName':'Holofoil'}]}""",
			"/tcg/71/1/products", "{'results':[]}", "/tcg/71/2/products", """
			{'results':[{'productId':7,'name':'Stitch - Promo','imageUrl':'x','extendedData':[{'name':'Number','value':'1/P1'}]}]}""",
			"/tcg/71/2/prices", "{'results':[]}");

	private static final String CATAN = """
			<?xml version="1.0" encoding="utf-8"?><items><item type="boardgame" id="13">
			<thumbnail>https://cf.geekdo-images.com/t.jpg</thumbnail><image>https://cf.geekdo-images.com/i.jpg</image>
			<name type="primary" sortindex="1" value="CATAN"/><name type="alternate" value="Los Colonos de Catán"/>
			<description>Trade &amp;amp; build</description><yearpublished value="1995"/><minplayers value="3"/><maxplayers value="4"/>
			<poll name="suggested_numplayers"><results numplayers="3"><result value="Best" numvotes="10"/></results>
			<results numplayers="4"><result value="Best" numvotes="40"/><result value="Recommended" numvotes="90"/></results></poll>
			<playingtime value="120"/><minage value="10"/>
			<link type="boardgamecategory" id="1" value="Economic"/><link type="boardgamecategory" id="2" value="Unknown"/>
			<link type="boardgamemechanic" id="3" value="Trading"/><link type="boardgamedesigner" id="4" value="Klaus Teuber"/>
			<link type="boardgamepublisher" id="5" value="(Self-Published)"/><link type="boardgamepublisher" id="6" value="KOSMOS"/>
			<statistics><ratings><usersrated value="120000"/><average value="7.09"/><averageweight value="2.28"/></ratings></statistics>
			</item></items>""";

	private static HttpServer server;

	private static TcgCsvConnector lorcana;

	private static TcgCsvConnector sealed;

	@BeforeAll
	static void start() throws Exception {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", ex -> {
			String reply = REPLIES.get(ex.getRequestURI().getPath());
			byte[] body = reply == null ? new byte[0] : reply.replace('\'', '"').getBytes(StandardCharsets.UTF_8);
			ex.sendResponseHeaders(reply == null ? 404 : 200, body.length == 0 ? -1 : body.length);
			ex.getResponseBody().write(body);
			ex.close();
		});
		server.start();
		Map<String, Object> config = Map.of("i.tcgcsv.api-url", "http://127.0.0.1:" + server.getAddress().getPort() + "/tcg",
				"i.tcgcsv.min-interval", "0ms");
		IntegrationProperties props = new Binder(new MapConfigurationPropertySource(config)).bindOrCreate("i", IntegrationProperties.class);
		lorcana = new TcgCsvConnector(new Game("TCGCSV_LORCANA", "LORCANA", 71), props, JsonMapper.builder().build(), Clock.systemUTC(),
				RATES);
		sealed = new TcgCsvConnector(new Game("SEALED_LORCANA", "LORCANA", 71, true), props, JsonMapper.builder().build(),
				Clock.systemUTC(), RATES);
	}

	@AfterAll
	static void stop() {
		server.stop(0);
	}

	private static final ExchangeRates RATES = org.mockito.Mockito.mock(ExchangeRates.class,
			call -> call.getMethod().getName().equals("rate") ? Double.valueOf(0.9) : null);

	@Test
	void cardsComeNewestSetFirstWithoutSealedProducts() {
		assertThat(lorcana.popular(Map.of(), 100)).containsExactly("9-53", "9-52", "2-7");
		ExternalRecord boo = lorcana.fetch(Map.of(), Map.of(), List.of("9-53", "9-999", "x")).getFirst();
		assertThat(boo.title()).isEqualTo("Boo - Energetic Child");
		assertThat(boo.description()).isEqualTo("Rush\nGo");
		assertThat(boo.releaseDate()).isEqualTo("2026-07-17");
		assertThat(boo.coverUrl()).isEqualTo("https://cdn/53_400w.jpg");
		assertThat(boo.attributes()).containsEntry("game", "LORCANA")
			.containsEntry("setCode", "13")
			.containsEntry("collectorNumber", "74")
			.containsEntry("rarity", "RARE")
			.containsEntry("rarityDetail", "Super Rare")
			.containsEntry("category", List.of("CHARACTER"))
			.containsEntry("ink", List.of("AMETHYST", "SAPPHIRE"))
			.containsEntry("subtypes", List.of("Storyborn", "Ally"))
			.containsEntry("franchise", "Monsters, Inc.")
			.containsEntry("cost", "2")
			.containsEntry("power", 3)
			.containsEntry("defense", 4)
			.containsEntry("cardType", "Character — Cost 2 · Power 3 · Defense 4")
			.containsEntry("marketPrice", Map.of("amount", 90L, "currency", "EUR"));
	}

	/** ADR-332: lo que no lleva número ni rareza es un producto sin abrir; las cajas de cajas no entran. */
	@Test
	void sealedProductsComeApart() {
		assertThat(sealed.popular(Map.of(), 100)).containsExactly("9-54");
		assertThat(sealed.section()).isEqualTo("LORCANA");
		ExternalRecord box = sealed.fetch(Map.of(), Map.of(), List.of("9-54", "9-53")).getFirst();
		assertThat(box.title()).isEqualTo("Attack of the Vine! - Booster Box");
		assertThat(box.coverUrl()).isEqualTo("https://cdn/54_400w.jpg");
		assertThat(box.attributes()).containsEntry("game", "LORCANA")
			.containsEntry("kind", "BOOSTER_BOX")
			.containsEntry("set", "Attack of the Vine!")
			.containsEntry("marketPrice", Map.of("amount", 10845L, "currency", "EUR"));
		assertThat(sealed.search(Map.of(), Map.of(), "vine box", 5)).extracting(ExternalHit::externalId).containsExactly("9-54");
		assertThat(List.of("Chaos Rising Elite Trainer Box", "Chaos Rising 3-Pack Blister [Charmeleon]", "Unova Mini Tin Display",
				"Starter Deck 09: Destiny Ignition Display", "Chaos Rising Booster Pack Art Bundle [Set of 4]",
				"Jujutsu Kaisen - Box Promotion Pack", "Unova Poster Collection", "Illumineer's Quest: Deep Trouble"))
			.extracting(SealedProducts::kind)
			.containsExactly("ELITE_TRAINER_BOX", "BLISTER", "TIN", "DECK", "BUNDLE", "BOOSTER_PACK", "COLLECTION", "OTHER");
	}

	@Test
	void anotherVersionHasItsOwnNumberAndAPromoNoDate() {
		assertThat(lorcana.fetch(Map.of(), Map.of(), List.of("9-52")).getFirst().attributes()).containsEntry("collectorNumber", "74_2")
			.containsEntry("rarity", "SPECIAL")
			.containsEntry("rarityDetail", "Enchanted")
			.containsEntry("treatment", List.of("ALTERNATE_ART"));
		ExternalRecord promo = lorcana.fetch(Map.of(), Map.of(), List.of("2-7")).getFirst();
		assertThat(promo.releaseDate()).isNull();
		// Dos ediciones no comparten código
		assertThat(promo.attributes()).containsEntry("setCode", "G2").containsEntry("treatment", List.of("EVENT"));
	}

	@Test
	void findsByNameAndByPrintedNumber() {
		assertThat(lorcana.search(Map.of(), Map.of(), "energetic boo", 5)).extracting(ExternalHit::externalId).containsExactly("9-53", "9-52");
		assertThat(lorcana.searchPrint(Map.of(), new PrintRef(null, "13", "74", null, null), 5)).hasSize(2);
		assertThat(lorcana.searchPrint(Map.of(), new PrintRef(null, null, "74", null, null), 5)).isEmpty();
	}

	@Test
	void numbersAndPartsAsEachGameWritesThem() {
		assertThat(List.of("BT26-033 SR", "T05 // T06", "021a/166", "UE24BT/REZ-1-011", "GEM184", "008/264"))
			.extracting(TcgCsvConnector::number)
			.containsExactly("BT26-033", "T05", "21a", "REZ-1-011", "GEM184", "8");
		assertThat(TcgCsvConnector.name("Son Goten - ST01-001", "ST01-001")).isEqualTo("Son Goten");
		assertThat(TcgCsvConnector.name("Puck (002)", "UE24BT/REZ-1-011")).isEqualTo("Puck");
		assertThat(TcgCsvConnector.parts("(Earth Federation) (Londo Bell)")).containsExactly("Earth Federation", "Londo Bell");
		assertThat(TcgCsvConnector.categories("Champion Unit")).containsExactly("UNIT");
		assertThat(TcgCsvConnector.categories("Digimon/Option")).containsExactly("DIGIMON", "OPTION");
	}

	@Test
	void boardGames() {
		var item = BoardGameGeekConnector.items(BoardGameGeekConnector.parse(CATAN)).getFirst();
		ExternalRecord catan = BoardGameGeekConnector.toRecord(item,
				Map.of("categories", Map.of("Economic", "ECONOMIC"), "mechanics", Map.of("Trading", "TRADING")));
		assertThat(catan.title()).isEqualTo("CATAN");
		assertThat(catan.typeCode()).isNull();
		assertThat(catan.attributes()).containsEntry("players", List.of("3", "4"))
			.containsEntry("bestPlayers", List.of("4"))
			.containsEntry("weight", "MEDIUM_LIGHT")
			.containsEntry("categories", List.of("ECONOMIC"))
			.containsEntry("mechanics", List.of("TRADING"))
			.containsEntry("publishers", List.of("KOSMOS"))
			.containsEntry("year", "1995")
			.containsEntry("rating", 71);
		assertThat(BoardGameGeekConnector.players(5, 99)).containsExactly("5", "6", "7", "8");
		assertThatThrownBy(() -> BoardGameGeekConnector.parse("<!DOCTYPE a [<!ENTITY x SYSTEM 'file:///c:/x'>]><a>&x;</a>"))
			.isInstanceOf(ConnectorException.class);
	}

	@Test
	void comicsKeepOnlyKnownPublishersAndTheirGenres() {
		assertThat(OpenLibraryComicsConnector.publishersOf(List.of("dc", "Planeta DeAgostini Cómics", "Paw Prints 2008-04-18", "ECC")))
			.containsExactly("DC Comics", "ECC Ediciones", "Planeta Cómic");
		assertThat(OpenLibraryComicsConnector.genresOf(List.of("Comics & graphic novels, superheroes", "Homicide", "Science fiction")))
			.containsExactly("SUPERHEROES", "SCI_FI");
	}

}
