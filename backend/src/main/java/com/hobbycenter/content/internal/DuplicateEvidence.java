package com.hobbycenter.content.internal;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.hobbycenter.configuration.AttributeDef;

/**
 * Si dos items del mismo tipo son el mismo, con todo lo que se sabe de ellos (ADR-235): sus nombres, los
 * códigos de barras, la fecha, cada atributo de su schema, las ediciones y las etiquetas. Vale para
 * cualquier hobby: de cada atributo se mira de qué clase es, y solo las consolas pesan aparte. La portada solo se
 * compara cuando lo demás no basta, porque hay que leer las dos imágenes.
 */
final class DuplicateEvidence {

	/** Puntuación desde la que se propone la pareja. */
	static final double MIN = 0.6;

	/** Con lo demás en este margen, decide la portada. */
	private static final double DOUBT = 0.4;

	private static final double CLEAR = 0.85;

	private static final double SAME_COVER = 0.9;

	private static final double OTHER_COVER = 0.5;

	/** Señales que no son atributos. */
	static final String TITLE = "@title";

	static final String CODE = "@code";

	static final String DATE = "@date";

	static final String EDITIONS = "@editions";

	static final String TAGS = "@tags";

	static final String COVER = "@cover";

	private static final String CONSOLES = "platforms";

	/** No dicen qué es el item: cambian con el tiempo o de una fuente a otra. */
	static final Set<String> VOLATILE = Set.of("rating", "score", "marketPrice", "marketPriceLow", "status", "year", "aliases",
			"originalTitle");

	/** Números romanos de una entrega; el «i» solo es también un pronombre inglés. */
	private static final Map<String, String> ROMAN = Map.ofEntries(Map.entry("ii", "2"), Map.entry("iii", "3"),
			Map.entry("iv", "4"), Map.entry("v", "5"), Map.entry("vi", "6"), Map.entry("vii", "7"), Map.entry("viii", "8"),
			Map.entry("ix", "9"), Map.entry("x", "10"), Map.entry("xi", "11"), Map.entry("xii", "12"),
			Map.entry("xiii", "13"), Map.entry("xiv", "14"), Map.entry("xv", "15"));

	private static final Set<String> FILLER = Set.of("the", "a", "an", "of", "and", "el", "la", "los", "las", "un", "una", "de",
			"del", "y", "in", "en");

	private static final Pattern WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

	private DuplicateEvidence() {
	}

	/**
	 * @param names título, título en cada idioma, original y otros nombres; el primero, el principal
	 * @param codes códigos de barras; @param editions nombres de sus ediciones; @param tags sus etiquetas
	 */
	record Facts(List<String> names, LocalDate date, Map<String, Object> attributes, Set<String> codes,
			Set<String> editions, Set<String> tags) {
	}

	/** @param same en qué coinciden y {@code different} en qué no: señales o claves de atributos */
	record Verdict(double score, List<String> same, List<String> different) {

		boolean isDuplicate() {
			return score >= MIN;
		}

	}

	/** @param cover parecido de las portadas (0-1), o negativo si no se pueden comparar; solo se pide si hace falta */
	static Verdict compare(Facts a, Facts b, List<AttributeDef> schema, DoubleSupplier cover) {
		List<String> same = new ArrayList<>();
		List<String> different = new ArrayList<>();
		double score = 0.3;
		if (sameName(a.names(), b.names()) && !otherNumber(a.names().getFirst(), b.names().getFirst())) {
			// Solo por un nombre alternativo es menos seguro: los comparten las entregas de una saga
			score = sameName(a.names().getFirst(), b.names().getFirst()) ? 0.7 : 0.55;
			same.add(TITLE);
		}
		else {
			different.add(TITLE);
		}
		if (shareAny(a.codes(), b.codes())) {
			score += 0.35;
			same.add(CODE);
		}
		if (a.date() != null && b.date() != null) {
			long days = Math.abs(ChronoUnit.DAYS.between(a.date(), b.date()));
			if (days <= 31) {
				score += days == 0 ? 0.1 : 0.05;
				same.add(DATE);
			}
			else {
				score -= 0.05;
				different.add(DATE);
			}
		}
		for (AttributeDef def : schema) {
			double weight = VOLATILE.contains(def.key()) ? 0
					: attribute(def, a.attributes().get(def.key()), b.attributes().get(def.key()));
			score += weight;
			if (weight != 0) {
				(weight > 0 ? same : different).add(def.key());
			}
		}
		if (shareAny(a.editions(), b.editions())) {
			score += 0.1;
			same.add(EDITIONS);
		}
		if (shareAny(a.tags(), b.tags())) {
			score += 0.05;
			same.add(TAGS);
		}
		// Con otro título hace falta algo más que coincidir en lo que comparte toda una saga
		boolean otherTitle = different.contains(TITLE) && !same.contains(CODE);
		if (otherTitle) {
			score = Math.min(score, 0.55);
		}
		// Para consolas que no se cruzan son juegos aparte, salvo que hasta la portada sea la misma
		if (different.contains(CONSOLES) && !same.contains(CODE)) {
			score = Math.min(score, 0.55);
		}
		if (score >= DOUBT && score < CLEAR && !otherTitle) {
			double alike = cover.getAsDouble();
			if (alike >= SAME_COVER) {
				score += 0.2;
				same.add(COVER);
			}
			else if (alike >= 0 && alike < OTHER_COVER) {
				score -= 0.05;
				different.add(COVER);
			}
		}
		return new Verdict(Math.clamp(score, 0, 1), List.copyOf(same), List.copyOf(different));
	}

	/**
	 * Lo que suma o resta un atributo que tienen los dos. Los de lista abierta (autor, desarrolladora,
	 * editorial, sello…) distinguen mucho; los de opciones fijas (géneros, consolas) los comparten muchos,
	 * salvo cuando solo admiten una y es otra: un manga y su novela no son lo mismo.
	 */
	private static double attribute(AttributeDef def, Object a, Object b) {
		Set<String> left = values(a);
		Set<String> right = values(b);
		if (left.isEmpty() || right.isEmpty()) {
			return 0;
		}
		boolean open = def.options() == null || def.options().isEmpty();
		return switch (def.type()) {
			case MULTI_ENUM -> shareAny(left, right) ? open ? 0.1 : 0.05 : open ? -0.25 : -0.1;
			case ENUM -> left.equals(right) ? open ? 0.1 : 0.05 : open && alike(left, right) ? 0.05 : -0.2;
			case STRING -> left.equals(right) ? 0.1 : 0;
			case INTEGER, DECIMAL -> number(a, b);
			case BOOLEAN, DATE, ITEM_REF -> left.equals(right) ? 0.05 : -0.05;
			case TEXT, URL, MONEY -> 0;
		};
	}

	/** Páginas, piezas, canciones…: dos fuentes no cuentan igual, pero no pueden diferir mucho. */
	private static double number(Object a, Object b) {
		if (!(a instanceof Number x) || !(b instanceof Number y)) {
			return 0;
		}
		double max = Math.max(Math.abs(x.doubleValue()), Math.abs(y.doubleValue()));
		double gap = max == 0 ? 0 : Math.abs(x.doubleValue() - y.doubleValue()) / max;
		return gap <= 0.05 ? 0.05 : gap > 0.4 ? -0.1 : 0;
	}

	private static Set<String> values(Object value) {
		Collection<?> all = value instanceof Collection<?> c ? c : value == null ? List.of() : List.of(value);
		return all.stream()
			.map(v -> String.join(" ", words(String.valueOf(v))))
			.filter(v -> !v.isEmpty())
			.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/** «Capcom» y «Capcom Co., Ltd.»: uno empieza como el otro. */
	private static boolean alike(Set<String> a, Set<String> b) {
		return a.stream().anyMatch(x -> b.stream().anyMatch(y -> x.startsWith(y + " ") || y.startsWith(x + " ")));
	}

	private static boolean shareAny(Set<String> a, Set<String> b) {
		return a.stream().anyMatch(b::contains);
	}

	// --- Nombres ---------------------------------------------------------------------------------

	/** Alguno de los nombres de uno es alguno de los del otro. */
	private static boolean sameName(List<String> a, List<String> b) {
		return a.stream().anyMatch(x -> b.stream().anyMatch(y -> sameName(x, y)));
	}

	/**
	 * El mismo nombre aunque cambien los signos, los artículos o una letra. Una palabra o un número de más
	 * es otra cosa: la segunda parte, un pack, un especial.
	 */
	static boolean sameName(String a, String b) {
		List<String> left = new ArrayList<>(words(a));
		List<String> right = new ArrayList<>(words(b));
		if (left.isEmpty() || right.isEmpty()) {
			return false;
		}
		// «Playstation» y «Play Station»
		if (String.join("", left).equals(String.join("", right))) {
			return true;
		}
		List<String> onlyLeft = without(left, right);
		List<String> onlyRight = without(right, left);
		onlyLeft.removeIf(w -> onlyRight.stream().filter(o -> typo(w, o)).findFirst().map(onlyRight::remove).orElse(false));
		// Un nombre hecho solo de artículos no se distingue si se quitan
		boolean named = left.stream().anyMatch(w -> !FILLER.contains(w) && right.contains(w));
		return named && FILLER.containsAll(onlyLeft) && FILLER.containsAll(onlyRight);
	}

	/** «Chapter 1» y «Chapter 2» aunque compartan otro nombre. */
	private static boolean otherNumber(String a, String b) {
		Set<String> left = numbers(a);
		Set<String> right = numbers(b);
		return !left.isEmpty() && !right.isEmpty() && !left.equals(right);
	}

	private static Set<String> numbers(String s) {
		return words(s).stream().filter(w -> w.matches("\\d+")).collect(Collectors.toSet());
	}

	private static List<String> without(List<String> from, List<String> other) {
		List<String> out = new ArrayList<>(from);
		other.forEach(out::remove);
		return out;
	}

	static List<String> words(String s) {
		String plain = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFKD)
			.replaceAll("\\p{M}+", "")
			.replace("'", "")
			.replace("’", "")
			.toLowerCase(Locale.ROOT);
		List<String> out = new ArrayList<>();
		for (String w : WORD.split(plain)) {
			if (!w.isEmpty()) {
				out.add(w.matches("0+\\d+") ? w.replaceFirst("^0+", "") : out.isEmpty() ? w : ROMAN.getOrDefault(w, w));
			}
		}
		return out;
	}

	/** Una errata: una letra distinta en una palabra larga. Con cifras, nunca. */
	private static boolean typo(String a, String b) {
		if (Math.min(a.length(), b.length()) < 6 || Math.abs(a.length() - b.length()) > 1 || a.matches(".*\\d.*")
				|| b.matches(".*\\d.*")) {
			return false;
		}
		int i = 0;
		while (i < Math.min(a.length(), b.length()) && a.charAt(i) == b.charAt(i)) {
			i++;
		}
		int j = 0;
		while (j < Math.min(a.length(), b.length()) - i && a.charAt(a.length() - 1 - j) == b.charAt(b.length() - 1 - j)) {
			j++;
		}
		return Math.max(a.length(), b.length()) - i - j <= 1;
	}

	/** Los nombres de un item, sin repetir. */
	static List<String> names(String title, Map<String, String> titleI18n, Map<String, Object> attributes) {
		Set<String> out = new LinkedHashSet<>();
		out.add(title);
		out.addAll(titleI18n.values());
		if (attributes.get("originalTitle") instanceof String s) {
			out.add(s);
		}
		if (attributes.get("aliases") instanceof String s) {
			out.addAll(List.of(s.split(" · ")));
		}
		return out.stream().filter(n -> n != null && !n.isBlank()).toList();
	}

	static Set<String> set(String[] values) {
		return values == null ? Set.of() : new HashSet<>(List.of(values));
	}

}
