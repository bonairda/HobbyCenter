package com.hobbycenter.integration.internal;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Qué productos de TCGplayer son algo sin abrir que alguien guarda, y de qué clase (ADR-332). La fuente no
 * lo dice: se sabe porque no tienen número ni rareza, y la clase sale de su nombre.
 */
final class SealedProducts {

	/** Palabras del nombre → clase; la primera que encaja. */
	private static final Map<Pattern, String> KINDS = new LinkedHashMap<>();

	/** Cajas de cajas para tiendas y los códigos sueltos del juego en línea. */
	private static final Pattern NOT_KEPT = Pattern.compile("\\bcase\\b( \\(|$)|^code card\\b", Pattern.CASE_INSENSITIVE);

	static {
		kind("ELITE_TRAINER_BOX", "elite trainer box");
		kind("BLISTER", "blister");
		kind("TIN", "\\btins?\\b");
		kind("DECK", "\\bdecks?\\b|starter set|prerelease|\\bkit\\b");
		kind("BUNDLE", "bundle");
		kind("BOOSTER_BOX", "booster (box|display)");
		kind("BOOSTER_PACK", "\\bpacks?\\b|\\bbooster\\b");
		kind("COLLECTION", "collection|trove|binder|poster|toolkit|\\bset\\b|\\bbox\\b");
	}

	private SealedProducts() {
	}

	private static void kind(String code, String words) {
		KINDS.put(Pattern.compile(words), code);
	}

	/** Con rareza son cartas sin numerar (fichas, DON!!, trozos de un póster), no productos. */
	static boolean sealed(String name, Map<String, String> data) {
		return !name.isBlank() && !data.containsKey("Rarity") && !data.containsKey("CardType") && !NOT_KEPT.matcher(name).find();
	}

	static String kind(String name) {
		String n = name.toLowerCase(Locale.ROOT);
		return KINDS.entrySet()
			.stream()
			.filter(k -> k.getKey().matcher(n).find())
			.map(Map.Entry::getValue)
			.findFirst()
			.orElse("OTHER");
	}

}
