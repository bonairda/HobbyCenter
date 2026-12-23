package com.hobbycenter.content.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import com.hobbycenter.configuration.HobbyCatalog.SetGrouping;
import org.junit.jupiter.api.Test;

class MarketPricesTests {

	private static final SetGrouping CARDS = new SetGrouping("setCode", "set", "collectorNumber", "rarity", "game", null,
			null, "marketPrice");

	private static String url(String title, Map<String, Object> attributes) {
		return MarketPrices.url(title, attributes, CARDS);
	}

	@Test
	void onePieceIsSearchedByItsPrintedNumber() {
		for (String number : new String[] { "OP13-118_p3", "OP13-118", "OP13-118_2", "OP13-118_r1_2" }) {
			assertThat(url("Monkey.D.Luffy (Red Super Alternate Art)", Map.of("game", "ONE_PIECE", "collectorNumber", number)))
				.endsWith("/OnePiece/Products/Search?searchString=OP13-118");
		}
		assertThat(url("Adio (Pirate Foil)", Map.of("game", "ONE_PIECE", "collectorNumber", "P-014_p2")))
			.endsWith("searchString=P-014");
	}

	@Test
	void theProductPageWinsAndOtherGamesKeepTheTitle() {
		assertThat(url("Zou", Map.of("game", "ONE_PIECE", "collectorNumber", "OP01-001", "cardmarketId", "55")))
			.endsWith("/OnePiece/Products?idProduct=55");
		assertThat(url("Zou", Map.of("game", "ONE_PIECE"))).endsWith("searchString=Zou");
		assertThat(url("Samurott", Map.of("game", "POKEMON", "collectorNumber", "BW-22"))).endsWith("searchString=Samurott");
	}

}
