package com.hobbycenter.collection.internal;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.hobbycenter.shared.web.ApiException;

/**
 * En qué idioma está cada copia de una carta (ADR-189): {@code {"ES": 2, "EN": 1}}. Las copias que no
 * salen aquí no tienen el idioma apuntado.
 */
final class CardLanguages {

	/** Los idiomas en que se imprimen las cartas, los más habituales primero. */
	static final List<String> CODES = List.of("ES", "EN", "JA", "FR", "DE", "IT", "PT", "KO", "ZH");

	/** Filtro: cartas con alguna copia sin idioma apuntado. */
	static final String NONE = "NONE";

	private static final Pattern ENTRY = Pattern.compile("([A-Za-z]{2})(?:\\s*[:=x]\\s*(\\d{1,6}))?");

	private CardLanguages() {
	}

	/** Comprueba lo que llega y quita los ceros. */
	static Map<String, Integer> validate(Map<String, Integer> in) {
		Map<String, Integer> out = new TreeMap<>();
		in.forEach((code, n) -> {
			String c = code == null ? "" : code.toUpperCase(Locale.ROOT);
			if (!CODES.contains(c) || n == null || n < 0 || n > 100_000) {
				throw ApiException.badRequest("validation", "languages: copies by language " + CODES);
			}
			if (n > 0) {
				out.put(c, n);
			}
		});
		return out;
	}

	static int copies(Map<String, Integer> languages) {
		return languages.values().stream().mapToInt(Integer::intValue).sum();
	}

	/** Con menos copias que las apuntadas, se quitan del idioma del que más hay. */
	static Map<String, Integer> fit(Map<String, Integer> languages, int quantity) {
		Map<String, Integer> out = new TreeMap<>(languages);
		for (int extra = copies(out) - quantity; extra > 0; extra = copies(out) - quantity) {
			String most = out.entrySet().stream().max(Comparator.comparingInt(Map.Entry::getValue)).orElseThrow().getKey();
			int left = out.get(most) - 1;
			if (left == 0) {
				out.remove(most);
			}
			else {
				out.put(most, left);
			}
		}
		return out;
	}

	/** Para el CSV: «EN:1 ES:2». */
	static String format(Map<String, Integer> languages) {
		return languages.isEmpty() ? null
				: languages.entrySet().stream().map(e -> e.getKey() + ":" + e.getValue()).collect(Collectors.joining(" "));
	}

	/** Del CSV: «EN:1 ES:2» o solo «ES», que vale para todas las copias. Null si no dice ninguno conocido. */
	static Map<String, Integer> parse(String text, int quantity) {
		if (text == null || text.isBlank()) {
			return null;
		}
		Map<String, Integer> out = new LinkedHashMap<>();
		for (String part : text.strip().split("[\\s,;]+")) {
			Matcher m = ENTRY.matcher(part);
			if (m.matches() && CODES.contains(m.group(1).toUpperCase(Locale.ROOT))) {
				out.put(m.group(1).toUpperCase(Locale.ROOT), m.group(2) == null ? quantity : Integer.parseInt(m.group(2)));
			}
		}
		return out.isEmpty() ? null : fit(out, Math.max(quantity, 1));
	}

}
