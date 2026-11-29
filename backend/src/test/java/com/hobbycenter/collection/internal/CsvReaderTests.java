package com.hobbycenter.collection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class CsvReaderTests {

	@Test
	void quotesNewlinesBomAndSemicolons() {
		List<List<String>> rows = CsvReader.parse("﻿titulo;notas\r\n\"Catan; edición\";\"Dice \"\"hola\"\"\nsegunda línea\"\r\n\r\nAzul;\n");
		assertThat(rows).containsExactly(List.of("titulo", "notas"),
				List.of("Catan; edición", "Dice \"hola\"\nsegunda línea"), List.of("Azul", ""));
	}

	@Test
	void commaSeparatedAndEmpty() {
		assertThat(CsvReader.parse("a,b\n1,2")).containsExactly(List.of("a", "b"), List.of("1", "2"));
		assertThat(CsvReader.parse("  ")).isEmpty();
	}

	@Test
	void titlesAreComparedWithoutAccentsOrCase() {
		assertThat(CollectionImportService.normalize("  Crónicas   del DESIERTO ")).isEqualTo("cronicas del desierto");
	}

	@Test
	void wishlistMaximumPrice() {
		assertThat(WishlistAlertService.priceOk(null, "EUR", null, null)).isTrue();
		assertThat(WishlistAlertService.priceOk(2000, "EUR", 1999L, "EUR")).isTrue();
		assertThat(WishlistAlertService.priceOk(2000, "EUR", 2001L, "EUR")).isFalse();
		assertThat(WishlistAlertService.priceOk(2000, "EUR", 1000L, "USD")).isFalse();
		assertThat(WishlistAlertService.priceOk(2000, "EUR", null, null)).isFalse();
	}

}
