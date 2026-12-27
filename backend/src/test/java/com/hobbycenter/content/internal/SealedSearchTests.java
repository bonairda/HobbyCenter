package com.hobbycenter.content.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

/** Nombre en nuestra fuente → el que tiene ese producto en Cardmarket (ADR-350). */
class SealedSearchTests {

	@ParameterizedTest
	@CsvSource(delimiter = '|', quoteCharacter = '~', textBlock = """
			POKEMON     | BOOSTER_PACK | Forbidden Light Booster Pack | Forbidden Light Booster
			POKEMON     | BOOSTER_PACK | Forbidden Light Sleeved Booster Pack | Forbidden Light Booster
			POKEMON     | TIN          | Legends of Galar Tin [Zamazenta V] | Legends of Galar Tins: Zamazenta V Tin
			POKEMON     | DECK         | Forbidden Light Theme Deck - "Tropical Takedown" [Alolan Exeggutor] | Forbidden Light: Tropical Takedown Theme Deck
			POKEMON     | BLISTER      | Scarlet & Violet Premium Checklane Blister [Machamp Line] | Scarlet & Violet: Machamp Premium Checklane Blister
			POKEMON     | BLISTER      | Brilliant Stars 3 Pack Blister [Leafeon] | Brilliant Stars: Leafeon 3-Pack Blister
			POKEMON     | ELITE_TRAINER_BOX | Mega Evolution Elite Trainer Box [Mega Lucario] | Mega Evolution: Mega Lucario Elite Trainer Box
			POKEMON     | COLLECTION   | Mythical Pokemon Collection Box [Meloetta] | Mythical Pokémon Collection: Meloetta
			MAGIC       | BOOSTER_BOX  | Universes Beyond: The Lord of the Rings: Tales of Middle-earth - Draft Booster Box | The Lord of the Rings: Tales of Middle-earth Draft Booster Box
			MAGIC       | DECK         | Innistrad: Midnight Hunt Commander Deck - Coven Counters | Commander: Innistrad: Midnight Hunt: "Coven Counters" Deck
			MAGIC       | BOOSTER_PACK | Champions of Kamigawa - Fat Pack | Champions of Kamigawa Fat Pack
			MAGIC       | OTHER        | Secret Lair Drop: Purrfection - Non-Foil Edition | Secret Lair Drop Series: Purrfection
			YUGIOH      | BOOSTER_BOX  | Legendary Duelists: Sisters of the Rose Booster Box [1st Edition] | Legendary Duelists: Sisters of the Rose Booster Box
			YUGIOH      | TIN          | 2016 Mega-Tin [Kaiba & Obelisk] | 2016 Mega-Tins: Yugi Tin
			YUGIOH      | TIN          | 2011 Collectors Tin: Wave 1 - Number 17: Leviathan Dragon | Collector's Tins 2011: No. 17 Leviath Dragon Tin
			POKEMON     | BLISTER      | 2-Pack Blister Pack [Raikou, Entei, & Suicune] | Legendary Beasts 2-Pack Blister
			MAGIC       | DECK         | Universes Beyond: Warhammer 40,000 - Forces of the Imperium Commander Deck | Commander: Warhammer 40,000: "Forces of the Imperium" Deck
			ONE_PIECE   | BOOSTER_BOX  | Two Legends - Booster Box | Two Legends Booster Box
			ONE_PIECE   | DECK         | Starter Deck 11: Charlotte Katakuri Display | Starter Deck: Charlotte Katakuri
			LORCANA     | DECK         | Disney Lorcana: Rise of the Floodborn Starter Deck (Amber & Sapphire) | Rise of the Floodborn: Amber & Sapphire Starter Deck
			LORCANA     | COLLECTION   | Disney Lorcana: Rise of the Floodborn Illumineer's Trove | Rise of the Floodborn Illumineer's Trove
			DRAGON_BALL | BOOSTER_BOX  | Raging Roar Booster Box | Raging Roar Booster Box [Fusion World]
			STAR_WARS_UNLIMITED | BOOSTER_BOX | Jump to Lightspeed - Booster Display | Jump to Lightspeed Booster Box
			FLESH_AND_BLOOD | BOOSTER_BOX | Monarch Booster Box [1st Edition] | Monarch - First Booster Box
			RIFTBOUND   | BOOSTER_PACK | Origins - Booster Pack | Origins Booster
			GUNDAM      | BOOSTER_BOX  | Newtype Rising Booster Box | Newtype Rising Booster Box
			""")
	void everySearchedWordIsInItsCardmarketName(String game, String kind, String ours, String theirs) {
		String words = SealedSearch.words(ours, game, kind);
		assertThat(theirs.toLowerCase(Locale.ROOT)).contains(words.toLowerCase(Locale.ROOT).split(" "));
		assertThat(words.split(" ")).hasSizeGreaterThan(1);
	}

	@Test
	void aSealedProductIsSearchedInItsGameByThoseWords() {
		assertThat(MarketPrices.url("Triumphant Booster Pack", Map.of("game", "POKEMON", "kind", "BOOSTER_PACK"), "POKEMON", null))
			.endsWith("/Pokemon/Products/Search?searchString=Triumphant+Booster");
		assertThat(MarketPrices.url("Origins - Booster Display", Map.of("game", "RIFTBOUND", "kind", "BOOSTER_BOX"), "RIFTBOUND", null))
			.endsWith("/Riftbound/Products/Search?searchString=Origins+Booster+Box");
		// Cardmarket no tiene Union Arena
		assertThat(MarketPrices.url("Inuyasha - Booster Box", Map.of("game", "UNION_ARENA", "kind", "BOOSTER_BOX"), "UNION_ARENA", null))
			.isNull();
	}

}
