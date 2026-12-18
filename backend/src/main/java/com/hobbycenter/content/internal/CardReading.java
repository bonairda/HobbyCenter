package com.hobbycenter.content.internal;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lo que se entiende del pie de una carta (ADR-127): código de la colección, número dentro de ella,
 * cuántas cartas tiene y año del copyright; en Yu-Gi-Oh!, el código de 8 cifras. Cada juego lo
 * escribe a su manera («R 0284 / FDN • EN», «SVI EN 025/198») y el texto llega con fallos del OCR,
 * así que de los códigos y números se guardan todos los candidatos: los confirma el catálogo.
 *
 * @param setCode el código más probable; null si no se reconoce ninguno
 * @param number el número más probable, sin ceros delante; null si no hay
 * @param total cartas de la colección («/198»)
 * @param passcode código de 8 cifras
 * @param tokens posibles códigos de colección
 * @param numbers posibles números
 */
record CardReading(String setCode, String number, Integer total, Integer year, String passcode, Set<String> tokens,
		Set<String> numbers) {

	private static final String LANGUAGE = "(?:EN|ES|SP|FR|DE|IT|PT|JP|JA|KO|KR|RU|CS|CT|ZH)";

	/** «025/198»: el OCR confunde O, l e I con cifras. */
	private static final Pattern FRACTION = Pattern
		.compile("(?<![0-9/])([0-9OIL|]{1,4})\\s?/\\s?([0-9OIL|]{2,4})(?![0-9/])");

	/** «TG05/TG30», «SWSH123», «GG12»: series especiales con letras. */
	private static final Pattern LETTERED = Pattern.compile("\\b((?:TG|GG|RC|SV|SWSH|SM|XY|BW|SVP)\\d{1,3})\\b");

	/** Magic desde 2015: la rareza y el número («R 0284», «0284 R»). */
	private static final Pattern RARITY_FIRST = Pattern.compile("\\b[CURMSLTP]\\s(\\d{1,4})\\b");

	private static final Pattern RARITY_LAST = Pattern.compile("\\b(\\d{1,4})\\s[CURMSLTP]\\b");

	private static final Pattern PADDED = Pattern.compile("\\b(0\\d{2,3})\\b");

	private static final Pattern YEAR = Pattern.compile("(?<!\\d)((?:19|20)\\d{2})(?!\\d)");

	private static final Pattern PASSCODE = Pattern.compile("(?<!\\d)(\\d{8})(?!\\d)");

	/** El código va delante del idioma: «FDN • EN», «SVI EN», o pegado y seguido del número, «SVIEN 025». */
	private static final Pattern BEFORE_LANGUAGE = Pattern.compile("\\b([A-Z0-9]{3,5})[^A-Z0-9]+" + LANGUAGE + "\\b");

	private static final Pattern GLUED_LANGUAGE = Pattern.compile("\\b([A-Z]{3})" + LANGUAGE + "\\s+\\d");

	private static final Pattern TOKEN = Pattern.compile("[A-Z0-9]{2,6}");

	static final CardReading EMPTY = new CardReading(null, null, null, null, null, Set.of(), Set.of());

	static CardReading of(String footer, int currentYear) {
		if (footer == null || footer.isBlank()) {
			return EMPTY;
		}
		String text = footer.toUpperCase(Locale.ROOT);

		Integer year = null;
		Matcher m = YEAR.matcher(text);
		while (m.find()) {
			int y = Integer.parseInt(m.group(1));
			if (y >= 1990 && y <= currentYear + 1 && (year == null || y > year)) {
				year = y;
			}
		}

		Set<String> numbers = new LinkedHashSet<>();
		Integer total = null;
		m = LETTERED.matcher(text);
		while (m.find()) {
			numbers.add(m.group(1));
		}
		m = FRACTION.matcher(text);
		while (m.find()) {
			String n = digits(m.group(1));
			String of = digits(m.group(2));
			if (!n.isEmpty() && of.length() >= 2) {
				numbers.add(n);
				total = total == null ? Integer.valueOf(of) : total;
			}
		}
		for (Pattern p : List.of(RARITY_FIRST, RARITY_LAST, PADDED)) {
			m = p.matcher(text);
			while (m.find()) {
				String n = digits(m.group(1));
				if (!n.isEmpty() && !YEAR.matcher(m.group(1)).matches()) {
					numbers.add(n);
				}
			}
		}

		m = PASSCODE.matcher(text);
		String passcode = m.find() ? m.group(1) : null;

		// En mayúsculas, como se imprimen: el texto de la carta («…fires. It is…») no es una colección
		List<String> codes = new ArrayList<>();
		for (Pattern p : List.of(BEFORE_LANGUAGE, GLUED_LANGUAGE)) {
			m = p.matcher(footer);
			while (m.find()) {
				if (m.group(1).chars().anyMatch(Character::isLetter)) {
					codes.add(m.group(1));
				}
			}
		}
		Set<String> tokens = new LinkedHashSet<>(codes);
		m = TOKEN.matcher(footer);
		while (m.find() && tokens.size() < 60) {
			tokens.add(m.group());
		}
		return new CardReading(codes.isEmpty() ? null : codes.getFirst(),
				numbers.isEmpty() ? null : numbers.iterator().next(), total, year, passcode, tokens, numbers);
	}

	/** Cifras sin ceros delante, con las letras que el OCR confunde ya cambiadas; vacío si es cero. */
	private static String digits(String raw) {
		return raw.replace('O', '0').replaceAll("[IL|]", "1").replaceFirst("^0+", "");
	}

}
