package com.hobbycenter.content.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Pie de las cartas tal y como llega del OCR (ADR-127). */
class CardReadingTests {

	private static CardReading read(String footer) {
		return CardReading.of(footer, 2026);
	}

	@Test
	void magic() {
		CardReading r = read("R 0284\nFDN • EN  Cornelius Brudi   ™ & © 2024 Wizards of the Coast");
		assertThat(r.setCode()).isEqualTo("FDN");
		assertThat(r.number()).isEqualTo("284");
		assertThat(r.year()).isEqualTo(2024);
		assertThat(r.passcode()).isNull();

		CardReading older = read("284/350 R\nM15 * ES » Artista");
		assertThat(older.setCode()).isEqualTo("M15");
		assertThat(older.number()).isEqualTo("284");
		assertThat(older.total()).isEqualTo(350);
	}

	@Test
	void pokemon() {
		CardReading r = read("Ilus. Ken Sugimori  G SVI EN 025/198 ©2023 Pokémon / Nintendo / 1995, 1998");
		assertThat(r.setCode()).isEqualTo("SVI");
		assertThat(r.number()).isEqualTo("25");
		assertThat(r.total()).isEqualTo(198);
		assertThat(r.year()).isEqualTo(2023);
		assertThat(read("SVIES O25/l98").number()).isEqualTo("25");
		assertThat(read("TG05/TG30").number()).isEqualTo("TG05");
		// Sin código de colección (las antiguas llevan un símbolo)
		CardReading old = read("4/102 ★ ©1995, 96, 98 Nintendo, Creatures, GAMEFREAK. ©1999 Wizards");
		assertThat(old.setCode()).isNull();
		assertThat(old.number()).isEqualTo("4");
		assertThat(old.total()).isEqualTo(102);
		assertThat(old.year()).isEqualTo(1999);
	}

	/** El texto de ambiente y el ilustrador no son la colección (cartas de verdad, ADR-157). */
	@Test
	void flavourTextIsNotTheSet() {
		CardReading r = read("Ilus. Tokumi Wada As it flies around, it shoots lightning\nLCT 035/103 and causes forest fires. It is\n©2026 Pokémon / Nintendo");
		assertThat(r.setCode()).isNull();
		assertThat(r.number()).isEqualTo("35");
		assertThat(r.tokens()).doesNotContain("FIRES", "IT", "AND");
		assertThat(read("Ilus. Masako Tomii\nIt raises grubs in the holes in its body. It secretes 007/103").setCode()).isNull();
	}

	@Test
	void yugioh() {
		CardReading r = read("46986414   ©1996 KAZUKI TAKAHASHI");
		assertThat(r.passcode()).isEqualTo("46986414");
		assertThat(r.number()).isNull();
	}

	/** El código de One Piece dice la colección y el número (ADR-230), aunque el OCR confunda O y 0. */
	@Test
	void onePiece() {
		CardReading r = read("SR 0P01-O24 ★ ©Eiichiro Oda/Shueisha");
		assertThat(r.number()).isEqualTo("OP01-024");
		assertThat(r.fullNumbers()).containsExactly("OP01-024");
		assertThat(read("ST0I-012 C").fullNumbers()).containsExactly("ST01-012");
		assertThat(read("Ray OP0S-090 BT").fullNumbers()).containsExactly("OP05-090");
		// Con el símbolo de al lado leído como más cifras
		assertThat(read("Baroque Works 0P05-07313").fullNumbers()).containsExactly("OP05-073");
		assertThat(read("P-001").fullNumbers()).containsExactly("P-001");
		assertThat(read("PRB01-001 EB02-061").fullNumbers()).containsExactlyInAnyOrder("PRB01-001", "EB02-061");
		assertThat(read("025/198 LOB-EN001").fullNumbers()).isEmpty();
	}

	@Test
	void otherGamesWithTheWholeCode() {
		assertThat(read("BT12-O34 SR").fullNumbers()).containsExactly("BT12-034");
		assertThat(read("8T5-086").fullNumbers()).containsExactly("BT5-086");
		assertThat(read("ST1-01 C").fullNumbers()).containsExactly("ST1-01");
		assertThat(read("GD05-002 LR").fullNumbers()).containsExactly("GD05-002");
		assertThat(read("FB05-025").fullNumbers()).containsExactly("FB05-025");
		assertThat(read("WTR001 EN").fullNumbers()).containsExactly("WTR001");
		assertThat(read("74/207 • EN • 13").fullNumbers()).isEmpty();
	}

	@Test
	void noise() {
		assertThat(read(null)).isEqualTo(CardReading.EMPTY);
		assertThat(read("~~ .. 2/2")).extracting(CardReading::number, CardReading::total).containsOnlyNulls();
	}

}
