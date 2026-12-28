package com.hobbycenter.integration.internal;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;

/**
 * Imagen de las cartas de Pokémon que TCGdex no tiene (ADR-188), en la web de pokemontcg.io, que
 * nombra de otra forma algunas expansiones y números. De lo que tampoco está allí (comprobado), null:
 * entonces, la de TCGplayer (ADR-354).
 */
final class PokemonImages {

	private static final String HOST = "https://images.pokemontcg.io/";

	/** Expansión de TCGdex → la de allí. */
	private static final Map<String, String> SETS = Map.ofEntries(Map.entry("swsh4.5sv", "swsh45sv"),
			Map.entry("sm7.5", "sm75"), Map.entry("swsh12.5gg", "swsh12pt5gg"), Map.entry("smp", "smp"),
			Map.entry("ecard2", "ecard2"), Map.entry("ecard3", "ecard3"), Map.entry("svp", "svp"),
			Map.entry("swshp", "swshp"), Map.entry("swsh9tg", "swsh9tg"), Map.entry("swsh10tg", "swsh10tg"),
			Map.entry("swsh11tg", "swsh11tg"), Map.entry("swsh12tg", "swsh12tg"), Map.entry("exu", "ex10"),
			Map.entry("hgssp", "hsp"), Map.entry("bog", "bp"), Map.entry("pop6", "pop6"),
			Map.entry("2011bw", "mcd11"), Map.entry("2012bw", "mcd12"), Map.entry("2016xy", "mcd16"),
			Map.entry("2019sm", "mcd19"), Map.entry("2021swsh", "mcd21"), Map.entry("2022swsh", "mcd22"),
			Map.entry("tk-ex-latia", "tk1a"), Map.entry("tk-ex-latio", "tk1b"), Map.entry("tk-ex-p", "tk2a"),
			Map.entry("tk-ex-m", "tk2b"));

	/** La colección clásica del 25.º aniversario (CC001…CC025) va allí por el número de la carta original. */
	private static final List<String> CLASSIC = List.of("2_A", "4_A", "15_A", "73_A", "8_A", "15_B", "15_C", "24_A",
			"20_A", "66_A", "9_A", "86_A", "88_A", "93_A", "17_A", "15_D", "109_A", "145_A", "107_A", "113_A", "114_A",
			"54_A", "97_A", "76_A", "60_A");

	/** Promos que allí no están, aunque su expansión sí. */
	private static final Pattern MISSING = Pattern
		.compile("svp-(102|175|176|19[0-2]|20[4589]|21\\d|22\\d|500)|swshp-SWSH(299|30\\d)|hgssp-HGSS18");

	private static final Pattern ID = Pattern.compile("(.+)-([A-Za-z0-9]+)");

	private PokemonImages() {
	}

	/** Foto de TCGplayer, por el número de producto que da TCGdex; null si no lo da. */
	static String product(JsonNode card) {
		for (JsonNode variant : card.path("variants_detailed")) {
			String id = CardTraits.product(variant.path("thirdParty").path("tcgplayer").asString(""));
			if (id != null) {
				return "https://tcgplayer-cdn.tcgplayer.com/product/" + id + "_in_1000x1000.jpg";
			}
		}
		return null;
	}

	static String url(String cardId) {
		Matcher m = ID.matcher(cardId);
		if (!m.matches() || MISSING.matcher(cardId).matches()) {
			return null;
		}
		if (m.group(1).equals("cel25cc") && m.group(2).matches("CC0\\d\\d")) {
			int n = Integer.parseInt(m.group(2).substring(2));
			return n < 1 || n > CLASSIC.size() ? null : HOST + "cel25c/" + CLASSIC.get(n - 1) + "_hires.png";
		}
		String set = SETS.get(m.group(1));
		if (set == null) {
			return null;
		}
		String number = m.group(2);
		if (set.startsWith("ecard")) {
			// Las 103a y 103b no están; las holográficas son H1, no H01
			if (number.matches("\\d+[a-z]")) {
				return null;
			}
			number = number.replaceFirst("^H0+", "H");
		}
		else if (number.matches("0+\\d+")) {
			number = number.replaceFirst("^0+", "");
		}
		return HOST + set + "/" + number + "_hires.png";
	}

}
