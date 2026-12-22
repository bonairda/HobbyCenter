package com.hobbycenter.collection.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import org.junit.jupiter.api.Test;

import com.hobbycenter.collection.internal.DeckService.Zone;
import com.hobbycenter.collection.internal.DeckText.Line;

/** Listas de mazos tal y como las exportan las webs y las apps (ADR-250). */
class DeckTextTests {

	@Test
	void readsTheUsualFormats() {
		assertThat(DeckText.parse("""
				Deck
				4 Lightning Bolt (M10) 146
				2x Fire // Ice
				1 Island

				Sideboard
				3 Duress
				SB: 1 Negate
				// un comentario
				""")).extracting(Line::zone, Line::quantity, Line::title, Line::set, Line::number)
			.containsExactly(tuple(Zone.MAIN, 4, "Lightning Bolt", "M10", "146"), tuple(Zone.MAIN, 2, "Fire // Ice", null, null),
					tuple(Zone.MAIN, 1, "Island", null, null), tuple(Zone.SIDE, 3, "Duress", null, null),
					tuple(Zone.SIDE, 1, "Negate", null, null));
		assertThat(DeckText.parse("Pokémon: 12\n3 Charizard ex OBF 125\n4 Nest Ball SVI 181 PH\nTotal Cards: 60"))
			.filteredOn(l -> l.quantity() > 0)
			.extracting(Line::quantity, Line::title, Line::set, Line::number)
			.containsExactly(tuple(3, "Charizard ex", "OBF", "125"), tuple(4, "Nest Ball", "SVI", "181"));
		assertThat(DeckText.parse("Leader\n1xOP01-001\nMain Deck\n4 OP01-016 Nami\n4 Nami (OP01-016)\nST01-011"))
			.extracting(Line::zone, Line::quantity, Line::title, Line::number)
			.containsExactly(tuple(Zone.EXTRA, 1, null, "OP01-001"), tuple(Zone.MAIN, 4, "Nami", "OP01-016"),
					tuple(Zone.MAIN, 4, "Nami", "OP01-016"), tuple(Zone.MAIN, 1, null, "ST01-011"));
	}

}
