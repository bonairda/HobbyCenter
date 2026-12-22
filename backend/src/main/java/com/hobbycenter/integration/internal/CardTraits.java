package com.hobbycenter.integration.internal;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Datos de una carta para los filtros del catálogo (ADR-139): año, categoría, el Pokémon que
 * sale en ella… Cada conector los saca de lo que le da su fuente; aquí, lo común.
 */
final class CardTraits {

	private CardTraits() {
	}

	/**
	 * Precio en Cardmarket en euros («12.5») como atributo de dinero (ADR-162): {amount: 1250, currency: EUR}.
	 * Nada si falta, es cero o no es un número. Con orden fijo, para que la huella de la ficha no cambie.
	 */
	static Map<String, Object> euros(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		try {
			java.math.BigDecimal v = new java.math.BigDecimal(value.strip());
			if (v.signum() <= 0 || v.compareTo(java.math.BigDecimal.valueOf(1_000_000)) > 0) {
				return null;
			}
			Map<String, Object> out = new java.util.LinkedHashMap<>();
			out.put("amount", v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValueExact());
			out.put("currency", "EUR");
			return out;
		}
		catch (NumberFormatException | ArithmeticException ex) {
			return null;
		}
	}

	/** Número de producto en Cardmarket, para enlazar su ficha (ADR-187). */
	static String product(String id) {
		return id != null && id.matches("[1-9]\\d{0,11}") ? id : null;
	}

	/** Año de salida, como texto: es una lista abierta de valores. */
	static String year(LocalDate released) {
		return released == null ? null : String.valueOf(released.getYear());
	}

	// --- Categoría --------------------------------------------------------------------------

	private static final Map<String, String> MAGIC_TYPES = Map.of("creature", "CREATURE", "instant", "INSTANT",
			"sorcery", "SORCERY", "enchantment", "ENCHANTMENT", "artifact", "ARTIFACT", "land", "LAND",
			"planeswalker", "PLANESWALKER", "battle", "BATTLE");

	/** «Legendary Artifact Creature — Golem // Land» → ARTIFACT, CREATURE, LAND. */
	static List<String> magicCategories(String typeLine) {
		Set<String> out = new LinkedHashSet<>();
		if (typeLine != null) {
			for (String face : typeLine.split("//")) {
				String main = face.split("—")[0];
				for (String word : main.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
					String code = MAGIC_TYPES.get(word);
					if (code != null) {
						out.add(code);
					}
				}
			}
		}
		return List.copyOf(out);
	}

	/** «Pokemon», «Trainer», «Energy» (TCGdex). */
	static List<String> pokemonCategory(String category) {
		return switch (category == null ? "" : category) {
			case "Pokemon" -> List.of("POKEMON");
			case "Trainer" -> List.of("TRAINER");
			case "Energy" -> List.of("ENERGY");
			default -> List.of();
		};
	}

	/** «Effect Monster», «Spell Card», «Trap Card»… (YGOPRODeck). */
	static List<String> yugiohCategory(String type) {
		String t = type == null ? "" : type;
		if (t.contains("Monster")) {
			return List.of("MONSTER");
		}
		if (t.contains("Spell")) {
			return List.of("SPELL");
		}
		return t.contains("Trap") ? List.of("TRAP") : List.of();
	}

	/** «Synchro Pendulum Effect Monster» → SYNCHRO, PENDULUM, EFFECT; nada si no es un monstruo. */
	static List<String> yugiohFrames(String type, String frame) {
		String t = ((type == null ? "" : type) + " " + (frame == null ? "" : frame)).toUpperCase(Locale.ROOT);
		if (t.contains("SKILL")) {
			return List.of("SKILL");
		}
		if (t.contains("TOKEN")) {
			return List.of("TOKEN");
		}
		if (!t.contains("MONSTER")) {
			return List.of();
		}
		List<String> out = new ArrayList<>();
		for (String kind : List.of("FUSION", "SYNCHRO", "XYZ", "LINK", "RITUAL", "PENDULUM", "EFFECT", "NORMAL")) {
			if (t.contains(kind)) {
				out.add(kind);
			}
		}
		return List.copyOf(out);
	}

	/** «Legendary Creature — Human Wizard // …» → Legendary, Human, Wizard. */
	static List<String> magicSubtypes(String typeLine) {
		List<String> out = new ArrayList<>();
		for (String face : (typeLine == null ? "" : typeLine).split("//")) {
			String[] parts = face.split("—", 2);
			for (String word : parts[0].trim().split("\\s+")) {
				if (Set.of("Legendary", "Basic", "Snow", "World").contains(word)) {
					out.add(word);
				}
			}
			if (parts.length > 1) {
				out.addAll(List.of(parts[1].trim().split("\\s+")));
			}
		}
		return values(out, 60, 12);
	}

	/** Lista abierta de valores: sin vacíos, repetidos ni los que no caben. */
	static List<String> values(List<String> raw, int maxLength, int maxItems) {
		return raw.stream()
			.filter(java.util.Objects::nonNull)
			// YGOPRODeck escribe algunos nombres con entidades («Legendary 5D&apos;s Decks»)
			.map(v -> v.replace("&apos;", "'").replace("&#039;", "'").replace("&amp;", "&").strip())
			.filter(v -> !v.isEmpty() && v.length() <= maxLength)
			.distinct()
			.limit(maxItems)
			.toList();
	}

	/** Coste «3.0» → «3»; nada si no es una cifra. */
	static String whole(String value) {
		return value != null && value.matches("\\d{1,7}(\\.\\d+)?") ? value.replaceFirst("\\..*$", "") : null;
	}

	/** Ataque o defensa; nada si depende de la partida («*», «X», «-1»). */
	static Integer stat(String value) {
		return value != null && value.matches("\\d{1,6}") ? Integer.valueOf(value) : null;
	}

	private static final Set<String> YUGIOH_ATTRIBUTES = Set.of("DARK", "LIGHT", "EARTH", "WATER", "FIRE", "WIND",
			"DIVINE");

	static String yugiohAttribute(String attribute) {
		String a = attribute == null ? "" : attribute.trim().toUpperCase(Locale.ROOT);
		return YUGIOH_ATTRIBUTES.contains(a) ? a : null;
	}

	private static final Set<String> POKEMON_TYPES = Set.of("GRASS", "FIRE", "WATER", "LIGHTNING", "PSYCHIC",
			"FIGHTING", "DARKNESS", "METAL", "FAIRY", "DRAGON", "COLORLESS");

	/** Los tipos de energía de un Pokémon («Fire», «Lightning»…), en mayúsculas. */
	static List<String> pokemonTypes(List<String> types) {
		Set<String> out = new LinkedHashSet<>();
		for (String t : types) {
			String code = t == null ? "" : t.trim().toUpperCase(Locale.ROOT);
			if (POKEMON_TYPES.contains(code)) {
				out.add(code);
			}
		}
		return List.copyOf(out);
	}

	// --- El Pokémon de la carta -------------------------------------------------------------

	/** Lo que se añade al nombre del Pokémon según la carta: «Pikachu ex», «Charizard VMAX»… */
	private static final Pattern SUFFIX = Pattern.compile(
			"(?i)[\\s-]+(ex|gx|v|vmax|vstar|v-union|break|lv\\.?\\s?x|prime|legend|star|tag team|☆|δ|◇|\\[.*]|\\{.*})$");

	/** Lo que va delante: «Dark», «Alolan», «Team Rocket's», «Brock's»… */
	private static final Pattern PREFIX = Pattern.compile(
			"(?i)^(dark|light|shining|radiant|mega|m|primal|alolan|galarian|hisuian|paldean|[^\\s]+(\\s[^\\s]+)?['’]s)\\s+");

	/**
	 * Los Pokémon que salen en una carta, a partir de su nombre: «Dark Charizard» → Charizard,
	 * «Pikachu & Zekrom-GX» → Pikachu y Zekrom. Solo si la carta es de un Pokémon: un entrenador
	 * o una energía no tienen (el número de la Pokédex no sirve: falta en las colecciones nuevas).
	 */
	static List<String> pokemon(String name, boolean isPokemon) {
		if (!isPokemon || name == null || name.isBlank()) {
			return List.of();
		}
		List<String> out = new ArrayList<>();
		for (String part : name.split("\\s*&\\s*")) {
			String clean = part.trim();
			for (String before = null; !clean.equals(before);) {
				before = clean;
				clean = SUFFIX.matcher(clean).replaceFirst("").trim();
				clean = PREFIX.matcher(clean).replaceFirst("").trim();
			}
			if (!clean.isEmpty() && clean.length() <= 40 && !out.contains(clean)) {
				out.add(clean);
			}
		}
		return out;
	}

}
