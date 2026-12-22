package com.hobbycenter.collection.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lee la lista de un mazo tal y como la exportan las webs y las apps de cartas (ADR-250): «4 Lightning Bolt
 * (M10) 146», «4x OP01-016», «3 Charizard ex OBF 125», con sus cabeceras («Sideboard», «Extra Deck»).
 */
final class DeckText {

	/** @param title nombre; null si la línea solo trae el número completo de la carta */
	record Line(String raw, DeckService.Zone zone, int quantity, String title, String set, String number) {
	}

	private static final Pattern COUNT = Pattern.compile("^(\\d{1,2})\\s*[xX×]?\\s+(.+)$|^(\\d{1,2})[xX×](.+)$");

	/** Número completo: el código de la edición y el de la carta. */
	private static final Pattern CODE = Pattern.compile("^[A-Z]{1,5}\\d{0,3}[A-Z]{0,3}-[A-Z]{0,3}\\d{2,4}[a-z]?$");

	/** «(M10) 146», «[M10] 146» o, sin paréntesis, «OBF 125» (Pokémon). */
	private static final Pattern PRINT = Pattern
		.compile("^(.+?)\\s+(?:[(\\[]([A-Za-z0-9-]{2,8})[)\\]](?:\\s+#?([A-Za-z0-9-]+))?|([A-Z][A-Z0-9-]{1,6})\\s+(\\d{1,3}))(?:\\s+\\*?[FE]\\*?|\\s+PH)?$");

	private DeckText() {
	}

	static List<Line> parse(String text) {
		List<Line> out = new ArrayList<>();
		DeckService.Zone zone = DeckService.Zone.MAIN;
		for (String raw : text.split("\\R")) {
			String line = raw.strip();
			if (line.isEmpty() || line.startsWith("//") || line.startsWith("##")) {
				continue;
			}
			boolean side = line.toUpperCase(Locale.ROOT).startsWith("SB:");
			if (side) {
				line = line.substring(3).strip();
			}
			Matcher m = COUNT.matcher(line);
			if (!m.matches()) {
				DeckService.Zone header = header(line);
				if (header != null) {
					zone = header;
					continue;
				}
				// Sin cantidad, una; pero solo si parece una carta
				if (!CODE.matcher(line).matches()) {
					if (!line.endsWith(":")) {
						out.add(new Line(raw.strip(), zone, 0, line, null, null));
					}
					continue;
				}
			}
			int quantity = m.matches() ? Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(3)) : 1;
			String card = m.matches() ? (m.group(2) != null ? m.group(2) : m.group(4)).strip() : line;
			if (quantity > 0) {
				out.add(card(raw.strip(), side ? DeckService.Zone.SIDE : zone, quantity, card));
			}
		}
		return out;
	}

	private static Line card(String raw, DeckService.Zone zone, int quantity, String card) {
		String[] words = card.split("\\s+");
		// «4 OP01-016 Nami» y «4 Nami OP01-016»: el número manda
		for (String word : List.of(words[0], words[words.length - 1])) {
			String code = word.replaceAll("[()\\[\\]]", "");
			if (CODE.matcher(code).matches()) {
				String name = card.replace(word, "").strip();
				return new Line(raw, zone, quantity, name.isEmpty() ? null : name, null, code);
			}
		}
		Matcher p = PRINT.matcher(card);
		if (p.matches()) {
			return new Line(raw, zone, quantity, p.group(1).strip(), p.group(2) != null ? p.group(2) : p.group(4),
					p.group(2) != null ? p.group(3) : p.group(5));
		}
		return new Line(raw, zone, quantity, card, null, null);
	}

	private static DeckService.Zone header(String line) {
		String h = line.replaceAll("[^\\p{L} ]", "").strip().toLowerCase(Locale.ROOT);
		return switch (h) {
			case "side", "sideboard", "side deck", "banquillo" -> DeckService.Zone.SIDE;
			case "extra", "extra deck", "commander", "leader", "líder", "digiegg", "digiegg deck", "digitama", "hero",
					"legend", "base", "leaders", "comandante" -> DeckService.Zone.EXTRA;
			case "deck", "main", "main deck", "maindeck", "mazo", "principal", "monster", "monsters", "spell", "spells",
					"trap", "traps", "pokémon", "pokemon", "trainer", "energy", "creatures", "lands", "character",
					"characters", "event", "events", "stage" -> DeckService.Zone.MAIN;
			default -> null;
		};
	}

}
