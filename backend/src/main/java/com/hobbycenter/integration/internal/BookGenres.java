package com.hobbycenter.integration.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Géneros de un libro a partir de las materias de Open Library (ADR-231), que son texto libre y a cientos
 * («Fiction, fantasy, epic», «Fantasy fiction», «nyt:…»). Cada género se reconoce por palabras enteras.
 */
final class BookGenres {

	private static final Map<String, Pattern> GENRES = new LinkedHashMap<>();

	private static void genre(String code, String words) {
		GENRES.put(code, Pattern.compile("\\b(?:" + words + ")\\b"));
	}

	static {
		genre("FANTASY", "fantasy|magic, fiction|wizards");
		genre("SCI_FI", "science fiction|sci-fi|dystopias?|dystopian");
		genre("MYSTERY", "mystery|detective|mysteries|crime fiction|crime, fiction");
		genre("THRILLER", "thrillers?|suspense|espionage");
		genre("HORROR", "horror|ghost stories|vampires");
		genre("ROMANCE", "romance|love stories");
		genre("HISTORICAL_FICTION", "historical fiction|fiction, historical");
		genre("ADVENTURE", "adventure|adventure stories|action & adventure");
		genre("CLASSICS", "classics|classic literature|classical literature");
		genre("SHORT_STORIES", "short stories");
		genre("POETRY", "poetry|poems");
		genre("DRAMA", "drama|plays");
		genre("COMICS", "comics|graphic novels?|comic books|manga");
		genre("HUMOR", "humor|humour|humorous fiction|humorous stories|satire");
		genre("YOUNG_ADULT", "young adult|young adult fiction|juvenile fiction");
		genre("CHILDREN", "children's fiction|children's stories|picture books");
		genre("BIOGRAPHY", "biography|autobiography|biographies|memoirs?");
		genre("PSYCHOLOGY", "psychology|psychological aspects");
		genre("SELF_HELP", "self-help|self-actualization|personal growth|conduct of life|success");
		genre("BUSINESS", "business|economics|finance|management|entrepreneurship");
		genre("PHILOSOPHY", "philosophy|ethics");
		genre("RELIGION", "religion|spirituality|christianity|islam|buddhism|spiritual life");
		genre("POLITICS", "political science|politics and government|politics");
		genre("HISTORY", "history");
		genre("SCIENCE", "(?<!political |social |computer |library )science|physics|biology|astronomy|mathematics|chemistry");
		genre("HEALTH", "health|medicine|medical|nutrition|fitness");
		genre("COOKING", "cooking|cookery|cookbooks");
		genre("ART", "art|design|photography|architecture");
		genre("TRAVEL", "travel|description and travel");
		genre("TECHNOLOGY", "technology|computers|programming|computer science");
	}

	/** De no ficción: en una novela, una materia suelta («History») es de qué trata, no su género. */
	private static final List<String> NON_FICTION = List.of("BIOGRAPHY", "PSYCHOLOGY", "SELF_HELP", "BUSINESS",
			"PHILOSOPHY", "RELIGION", "POLITICS", "HISTORY", "SCIENCE", "HEALTH", "COOKING", "ART", "TRAVEL",
			"TECHNOLOGY");

	private static final Pattern FICTION = Pattern.compile("\\b(?:fiction|novels?)\\b(?<!non-fiction|nonfiction)");

	private BookGenres() {
	}

	static List<String> of(List<String> subjects) {
		boolean fiction = false;
		List<String> found = new ArrayList<>();
		for (String raw : subjects) {
			String s = raw.toLowerCase(Locale.ROOT).replace('’', '\'');
			fiction |= FICTION.matcher(s).find();
			// «Science fiction» no es de ciencia
			String subject = s.replace("science fiction", "sci-fi").replace("historical fiction", "fiction, historical");
			GENRES.forEach((code, words) -> {
				if (!found.contains(code) && words.matcher(subject).find()) {
					found.add(code);
				}
			});
		}
		if (fiction) {
			found.removeAll(NON_FICTION);
			found.addFirst("FICTION");
		}
		return List.copyOf(found.size() > 8 ? found.subList(0, 8) : found);
	}

}
