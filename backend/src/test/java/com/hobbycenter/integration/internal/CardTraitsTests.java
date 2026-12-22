package com.hobbycenter.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Lo que se saca de una carta para los filtros del catálogo (ADR-139). */
class CardTraitsTests {

	@Test
	void findsThePokemonOfACard() {
		assertThat(CardTraits.pokemon("Pikachu ex", true)).containsExactly("Pikachu");
		assertThat(CardTraits.pokemon("Charizard VMAX", true)).containsExactly("Charizard");
		assertThat(CardTraits.pokemon("Dark Charizard", true)).containsExactly("Charizard");
		assertThat(CardTraits.pokemon("Team Rocket's Mewtwo ex", true)).containsExactly("Mewtwo");
		assertThat(CardTraits.pokemon("Brock's Onix", true)).containsExactly("Onix");
		assertThat(CardTraits.pokemon("Alolan Vulpix GX", true)).containsExactly("Vulpix");
		assertThat(CardTraits.pokemon("Pikachu & Zekrom-GX", true)).containsExactly("Pikachu", "Zekrom");
		assertThat(CardTraits.pokemon("Mr. Mime", true)).containsExactly("Mr. Mime");
		assertThat(CardTraits.pokemon("Darkrai V", true)).containsExactly("Darkrai");
		// Un entrenador o una energía no son un Pokémon
		assertThat(CardTraits.pokemon("Professor's Research", false)).isEmpty();
	}

	@Test
	void sortsCardsIntoCategories() {
		assertThat(CardTraits.magicCategories("Legendary Artifact Creature — Golem")).containsExactly("ARTIFACT",
				"CREATURE");
		assertThat(CardTraits.magicCategories("Instant // Sorcery")).containsExactly("INSTANT", "SORCERY");
		assertThat(CardTraits.magicCategories("Basic Land — Forest")).containsExactly("LAND");
		assertThat(CardTraits.yugiohCategory("Effect Monster")).containsExactly("MONSTER");
		assertThat(CardTraits.yugiohCategory("Spell Card")).containsExactly("SPELL");
		assertThat(CardTraits.yugiohCategory("Skill Card")).isEmpty();
		assertThat(CardTraits.pokemonCategory("Trainer")).containsExactly("TRAINER");
	}

	@Test
	void keepsOnlyKnownValues() {
		assertThat(CardTraits.pokemonTypes(List.of("Fire", "Lightning", "Unknown"))).containsExactly("FIRE", "LIGHTNING");
		assertThat(CardTraits.yugiohAttribute("dark")).isEqualTo("DARK");
		assertThat(CardTraits.yugiohAttribute("LAUGH")).isNull();
		assertThat(CardTraits.year(LocalDate.of(1999, 1, 9))).isEqualTo("1999");
		assertThat(CardTraits.year(null)).isNull();
	}

	/** ADR-231: lo que filtra cada juego. */
	@Test
	void readsWhatEachGameFiltersBy() {
		assertThat(CardTraits.magicSubtypes("Legendary Creature — Elf Druid // Land")).containsExactly("Legendary", "Elf", "Druid");
		assertThat(CardTraits.magicSubtypes("Instant")).isEmpty();
		assertThat(CardTraits.yugiohFrames("Synchro Tuner Effect Monster", "synchro")).contains("SYNCHRO");
		assertThat(CardTraits.yugiohFrames("Spell Card", "spell")).isEmpty();
	}

	/** ADR-162: el precio de Cardmarket como dinero en céntimos. */
	@Test
	void marketPriceIsKeptInCents() {
		assertThat(CardTraits.euros("12.5")).containsExactly(java.util.Map.entry("amount", 1250L),
				java.util.Map.entry("currency", "EUR"));
		assertThat(CardTraits.euros("0.085")).containsEntry("amount", 9L);
		assertThat(CardTraits.euros("0")).isNull();
		assertThat(CardTraits.euros("")).isNull();
		assertThat(CardTraits.euros("N/A")).isNull();
		assertThat(CardTraits.euros(null)).isNull();
	}

}
