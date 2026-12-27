package com.hobbycenter.content.internal;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Con qué palabras se busca en Cardmarket un producto precintado (ADR-350). Su nombre viene de TCGplayer, y
 * Cardmarket los llama de otra forma: «Triumphant Booster» y no «Triumphant Booster Pack». Se dejan solo las
 * palabras que están en los dos: mejor varios resultados que ninguno.
 */
final class SealedSearch {

	/** Lo que TCGplayer añade y Cardmarket no, o lo dice de otra manera; en orden. */
	private static final String[][] WORDS = {
			// La marca, que ya es la sección en la que se busca
			{ "\\b(Disney Lorcana|Universes Beyond|Star Wars: Unlimited)\\s*[:-]?\\s", " " },
			{ "\\bPok[eé]mon( TCG)?\\b:?", " " },
			// Secret Lair: allí no se distingue el acabado en el nombre
			{ "-?\\s*\\b(Traditional |Rainbow |Galaxy |Non-?|Etched )*Foil( Etched)? Edition\\b", " " },
			{ "\\b(Secret Lair( Drop)?: )?Secret Lair x\\b", "Secret Lair" },
			// La tirada: allí es otro producto o va con otra palabra («First»)
			{ "-\\s*(1st|Unlimited) Edition\\s*$", " " },
			// Sobres y cajas
			{ "\\bSleeved ((\\w+ )?Booster)\\b", "$1" }, { "\\bBooster Packs?\\b", "Booster" },
			{ "\\bBooster Display\\b", "Booster Box" }, { "\\bBlister Pack\\b", "Blister" },
			{ "\\b(Single|\\d+)[ -]Pack( \\w+)? Blister\\b", "Blister" },
			{ "\\b(Premium )?Checklane Blister\\b", "Blister" }, { "\\bCollection Box\\b", "Collection" },
			{ "(?<!Booster )\\bDisplay( Box)?\\s*$", " " },
			// «Starter Deck 6: Absolute Justice» allí es «Starter Deck: Absolute Justice»
			{ "\\bStarter Deck \\d{1,2}\\b", "Starter Deck" } };

	private static final Pattern NOTE = Pattern.compile("\\[([^\\]]*)]|\\(([^)]*)\\)");

	/** Una nota que dice cuál es («Zamazenta V»), no de qué tirada ni cuántos trae. */
	private static final Pattern WHICH = Pattern.compile("\\p{L}[\\p{L}'.-]*( [\\p{L}'.-]+){0,2}");

	private static final Pattern NOT_WHICH = Pattern.compile(
			"edition|\\bset\\b|exclusive|retail|sealed|display|shadowless|bundle|\\bcase\\b|convention|wave|mini", Pattern.CASE_INSENSITIVE);

	/** Donde la nota es parte del nombre en Cardmarket. */
	private static final Set<String> NAMED = Set.of("TIN", "ELITE_TRAINER_BOX", "BLISTER", "COLLECTION", "DECK");

	private static final Pattern YEAR_TIN = Pattern.compile("^((?:19|20)\\d\\d)\\b.*?\\b(Mega-Tin|Tin)s?\\b.*", Pattern.CASE_INSENSITIVE);

	private SealedSearch() {
	}

	static String words(String title, String game, String kind) {
		String name = title.replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"');
		Matcher tin = YEAR_TIN.matcher(name);
		if ("YUGIOH".equals(game) && tin.matches()) {
			// «2011 Collectors Tin: Wave 1 - Number 17…» es «Collector's Tins 2011: No. 17…»: las latas de ese año
			return tin.group(1) + " " + tin.group(2);
		}
		String which = "";
		Matcher note = NOTE.matcher(name);
		// Una baraja con su nombre entre comillas ya dice cuál es; una de campeonato, de quién
		if (NAMED.contains(kind) && !name.contains("\"") && !name.contains("World Championship")) {
			while (note.find()) {
				String text = (note.group(1) == null ? note.group(2) : note.group(1)).replaceAll("(?i)\\s+line$", "").strip();
				if (which.isEmpty() && WHICH.matcher(text).matches() && !NOT_WHICH.matcher(text).find()) {
					which = text;
				}
			}
		}
		name = NOTE.matcher(name).replaceAll(" ").strip();
		for (String[] w : WORDS) {
			name = name.replaceAll("(?i)" + w[0], w[1]).strip();
		}
		String words = clean(name);
		if (!words.contains(" ")) {
			// «2-Pack Blister [Raikou, Entei, & Suicune]»: sin nada más, cuántos sobres trae
			words = clean(NOTE.matcher(title).replaceAll(" "));
		}
		String lower = " " + words.toLowerCase(Locale.ROOT) + " ";
		for (String w : clean(which).split(" ")) {
			if (!w.isEmpty() && !lower.contains(" " + w.toLowerCase(Locale.ROOT) + " ")) {
				words += " " + w;
			}
		}
		return words.isBlank() ? title : words;
	}

	/** Sin signos sueltos; los de dentro de una palabra se quedan («Middle-earth», «40,000»). */
	private static String clean(String text) {
		return Arrays.stream(text.split("[\\s:\"/!?]+|,(?!\\d)"))
			.map(w -> w.replaceAll("^[-–&+.]+|[-–&+]+$", ""))
			.filter(w -> !w.isEmpty())
			.collect(Collectors.joining(" "));
	}

}
