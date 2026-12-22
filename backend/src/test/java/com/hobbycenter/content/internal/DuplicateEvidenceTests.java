package com.hobbycenter.content.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.AttributeDef.Option;
import com.hobbycenter.configuration.AttributeType;
import com.hobbycenter.content.internal.DuplicateEvidence.Facts;
import com.hobbycenter.content.internal.DuplicateEvidence.Verdict;

/** Cuándo dos items son el mismo (ADR-235), con parejas reales del catálogo. */
class DuplicateEvidenceTests {

	private static final List<AttributeDef> SCHEMA = List.of(def("developer", AttributeType.ENUM, false),
			def("author", AttributeType.ENUM, false), def("platforms", AttributeType.MULTI_ENUM, true),
			def("format", AttributeType.ENUM, true), def("rating", AttributeType.INTEGER, false));

	private static AttributeDef def(String key, AttributeType type, boolean options) {
		return new AttributeDef(key, Map.of(), type, false, options ? List.of(new Option("X", Map.of())) : List.of(),
				AttributeDef.Rules.NONE, false, true, 0, null);
	}

	private static Facts item(String title, LocalDate date, Map<String, Object> attributes, String... codes) {
		return new Facts(List.of(title), date, attributes, Set.of(codes), Set.of(), Set.of());
	}

	private static Verdict compare(Facts a, Facts b) {
		return DuplicateEvidence.compare(a, b, SCHEMA, () -> -1);
	}

	@Test
	void sameNameDespiteSignsArticlesAndTypos() {
		for (String[] p : new String[][] { { "Castillo del Dragón Rojo", "Castillo del Dragon Rojo." },
				{ "The Lightning Thief", "Lightning thief" }, { "Final Fantasy VII", "Final Fantasy 7" },
				{ "Haunting Adeline", "Hauntin Adeline" }, { "Play Station All-Stars", "PlayStation All Stars" } }) {
			assertThat(DuplicateEvidence.sameName(p[0], p[1])).as(p[0]).isTrue();
		}
		for (String[] p : new String[][] { { "Monthly Pack #14", "Monthly Pack #10" }, { "PopCap Hits!", "PopCap Hits! Vol 2" },
				{ "Umineko Episode 3: Banquet", "Umineko Episode 4: Banquet" }, { "Slime Season 2", "Slime Season 2 Part 2" },
				{ "Battle Network 3 White", "Battle Network 3 Blue" }, { "The Who", "The The" }, { "FIFA 19", "FIFA 20" } }) {
			assertThat(DuplicateEvidence.sameName(p[0], p[1])).as(p[0]).isFalse();
		}
	}

	@Test
	void everythingElseDecides() {
		LocalDate day = LocalDate.of(2004, 6, 28);
		// Mismo título y fecha parecida, pero de otro estudio y para otras consolas
		assertThat(compare(item("Spider-Man 2", day, Map.of("developer", "Treyarch", "platforms", List.of("PS2"))),
				item("Spider-Man 2", day.plusDays(1), Map.of("developer", "Digital Eclipse", "platforms", List.of("GBA"))))
			.isDuplicate()).isFalse();
		// Un manga y su novela
		assertThat(compare(item("Fate/strange Fake", day, Map.of("author", "Shizuki Morii", "format", "MANGA")),
				item("Fate/strange Fake", day, Map.of("author", "Ryougo Narita", "format", "NOVEL"))).isDuplicate()).isFalse();
		Verdict same = compare(item("Ultimate Arena", day, Map.of("developer", "Triverske", "platforms", List.of("PC"), "rating", 90)),
				item("Ultimate Arena", day, Map.of("platforms", List.of("LINUX", "PC"), "rating", 10)));
		assertThat(same.isDuplicate()).isTrue();
		assertThat(same.same()).containsExactly(DuplicateEvidence.TITLE, DuplicateEvidence.DATE, "platforms");
		// Con otro título, solo si comparten código de barras
		assertThat(compare(item("Dune", null, Map.of("author", "Frank Herbert"), "9780441013593"),
				item("Dune (tapa dura)", null, Map.of("author", "Frank Herbert"), "9780441013593")).isDuplicate()).isTrue();
		assertThat(compare(item("Dune", null, Map.of("author", "Frank Herbert")),
				item("Dune Messiah", null, Map.of("author", "Frank Herbert"))).isDuplicate()).isFalse();
	}

	@Test
	void anAlternativeNameOrOtherConsolesAreNotEnough() {
		Facts one = new Facts(List.of("Silver Creek Falls: Chapter 1", "Silver Creek Falls"), null, Map.of("developer", "Sinclair"),
				Set.of(), Set.of(), Set.of());
		Facts two = new Facts(List.of("Silver Creek Falls: Chapter 2", "Silver Creek Falls"), null, Map.of("developer", "Sinclair"),
				Set.of(), Set.of(), Set.of());
		assertThat(compare(one, two).isDuplicate()).isFalse();
		Facts n64 = item("Mario Golf", null, Map.of("developer", "Camelot", "platforms", List.of("N64")));
		Facts gbc = item("Mario Golf", null, Map.of("developer", "Camelot", "platforms", List.of("GBC")));
		assertThat(compare(n64, gbc).isDuplicate()).isFalse();
		assertThat(DuplicateEvidence.compare(n64, gbc, SCHEMA, () -> 0.97).isDuplicate()).isTrue();
	}

	@Test
	void theCoverOnlyBreaksTies() {
		Facts a = item("Spider-Man 2", null, Map.of("developer", "Treyarch"));
		Facts b = item("Spider-Man 2", null, Map.of("developer", "Backbone"));
		assertThat(DuplicateEvidence.compare(a, b, SCHEMA, () -> 0.95).isDuplicate()).isTrue();
		assertThat(DuplicateEvidence.compare(a, b, SCHEMA, () -> 0.2).isDuplicate()).isFalse();
		// Si lo demás ya lo deja claro, ni se mira
		Facts c = item("Spider-Man 2", LocalDate.EPOCH, Map.of("developer", "Treyarch"));
		DuplicateEvidence.compare(c, c, SCHEMA, () -> {
			throw new AssertionError("no hacía falta");
		});
	}

}
