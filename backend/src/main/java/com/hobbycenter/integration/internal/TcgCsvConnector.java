package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.plain;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.hobbycenter.shared.pricing.ExchangeRates;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Juegos de cartas que salen de TCGCSV (ADR-246; sin clave), que publica cada día el catálogo y los
 * precios de TCGplayer. Cada juego es una categoría suya y aquí una integración ({@link TcgCsvGames}).
 * Se pide por ediciones: el id de una carta lleva la suya («{edición}-{producto}»). Los productos
 * sin número (sobres, cajas, mazos) no son cartas: los trae el conector de precintados del mismo juego
 * ({@link SealedProducts}, ADR-332).
 */
class TcgCsvConnector implements CatalogConnector {

	private static final Duration CACHE = Duration.ofHours(6);

	private static final Pattern ID = Pattern.compile("(\\d{1,9})-(\\d{1,9})");

	/** Ediciones que se bajan para buscar por nombre si aún no están en memoria. */
	private static final int SEARCH_GROUPS = 10;

	/** Ediciones enteras en memoria: la importación las pide seguidas y no hace falta tener más. */
	private static final int FULL_GROUPS = 3;

	private static final Map<String, String> COLORS = Map.of("red", "R", "blue", "U", "green", "G", "yellow", "Y",
			"purple", "P", "black", "B", "white", "W");

	/** Palabra del tipo de carta → categoría; la primera que encaja. */
	private static final Map<String, String> CATEGORIES = new LinkedHashMap<>();

	/** Código impreso o nombre → a qué rareza de los demás juegos equivale y cómo se llama. */
	private static final Map<String, List<String>> RARITIES = new HashMap<>();

	private static final Map<String, String> TREATMENTS = new LinkedHashMap<>();

	private static void rarity(String common, String name, String... codes) {
		RARITIES.put(name.toLowerCase(Locale.ROOT), List.of(common, name));
		for (String c : codes) {
			RARITIES.put(c.toLowerCase(Locale.ROOT), List.of(common, name));
		}
	}

	static {
		for (String type : List.of("digi-egg", "digimon", "tamer", "option", "leader", "base", "unit", "upgrade", "event",
				"token", "character", "action", "item", "location", "legend", "rune", "gear", "battlefield", "spell", "pilot",
				"command", "resource", "extra", "battle", "site", "hero", "weapon", "equipment", "instant", "attack reaction",
				"defense reaction", "mentor", "ally")) {
			CATEGORIES.put(type, switch (type) {
				case "digi-egg" -> "DIGI_EGG";
				case "attack reaction", "defense reaction" -> "REACTION";
				case "battle" -> "FIGHTER";
				default -> type.toUpperCase(Locale.ROOT);
			});
		}
		rarity("COMMON", "Common", "C");
		rarity("UNCOMMON", "Uncommon", "U", "UC");
		rarity("RARE", "Rare", "R");
		rarity("RARE", "Super Rare", "SR");
		rarity("RARE", "Epic");
		rarity("RARE", "Majestic", "M");
		rarity("MYTHIC", "Legendary");
		rarity("MYTHIC", "Legend Rare", "LR");
		rarity("MYTHIC", "Secret Rare", "SEC", "SCR");
		rarity("MYTHIC", "Ultimate Rare", "UR");
		rarity("SPECIAL", "Leader", "L");
		rarity("SPECIAL", "Promo", "P", "PR");
		TREATMENTS.put("alternate art", "ALTERNATE_ART");
		TREATMENTS.put("alternative art", "ALTERNATE_ART");
		TREATMENTS.put("parallel", "PARALLEL");
		TREATMENTS.put("full art", "FULL_ART");
		TREATMENTS.put("extended art", "EXTENDED_ART");
		TREATMENTS.put("borderless", "BORDERLESS");
		TREATMENTS.put("showcase", "SHOWCASE");
		TREATMENTS.put("hyperspace", "HYPERSPACE");
		TREATMENTS.put("prestige", "PRESTIGE");
		TREATMENTS.put("foil", "SPECIAL_FOIL");
		TREATMENTS.put("reprint", "REPRINT");
	}

	/**
	 * @param code código de la integración; @param section valor de «game» de sus cartas
	 * @param category número de categoría de TCGplayer
	 * @param sealed trae los productos sin abrir en vez de las cartas
	 */
	record Game(String code, String section, int category, boolean sealed) {

		Game(String code, String section, int category) {
			this(code, section, category, false);
		}

	}

	private record Group(int id, String name, String code, LocalDate released, boolean promo) {
	}

	/** Una carta ya limpia. {@code number} la distingue de las demás de su edición. */
	private record Card(String id, String name, String number, String image, Map<String, String> data) {
	}

	/** Lo justo para buscar. */
	private record Light(String id, String name, String number, String image) {
	}

	private record Groups(Map<Integer, Group> byId, Instant at) {
	}

	private record Full(Map<String, Card> cards, Map<String, BigDecimal> prices, Instant at) {
	}

	private final Game game;

	private final ConnectorHttp http;

	private final ExchangeRates rates;

	private final Clock clock;

	private volatile Groups groups;

	private final Map<Integer, List<Light>> index = new ConcurrentHashMap<>();

	private final Map<Integer, Full> recent = new LinkedHashMap<>();

	TcgCsvConnector(Game game, IntegrationProperties props, JsonMapper json, Clock clock, ExchangeRates rates) {
		this.game = game;
		this.http = new ConnectorHttp("TCGCSV", props.tcgcsv(), props.userAgent(), json, clock);
		this.rates = rates;
		this.clock = clock;
	}

	@Override
	public String code() {
		return game.code();
	}

	@Override
	public String section() {
		return game.section();
	}

	@Override
	public boolean livePrices() {
		return true;
	}

	@Override
	public List<String> credentialKeys() {
		return List.of();
	}

	@Override
	public void test(Map<String, String> credentials) {
		groups = null;
		if (groups().isEmpty()) {
			throw new ConnectorException("TCGCSV returned no sets", false);
		}
	}

	/** Todas las palabras, en el nombre, el número o la edición; las más nuevas primero. */
	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		List<String> words = Arrays.stream(normalize(cleanQuery(q)).split(" ")).filter(w -> !w.isEmpty()).toList();
		if (words.isEmpty()) {
			return List.of();
		}
		return find(limit, (group, c) -> {
			String in = normalize(c.name() + " " + c.number() + " " + group.name() + " " + group.code());
			return words.stream().allMatch(in::contains);
		});
	}

	@Override
	public List<ExternalHit> searchPrint(Map<String, String> credentials, PrintRef print, int limit) {
		// Un número suelto («74») está en todas las ediciones: solo con el suyo dice qué carta es
		boolean whole = print.number() != null && print.number().matches(".*[A-Za-z].*\\d{2,3}");
		if (game.sealed() || print.number() == null || !whole && print.setCode() == null) {
			return List.of();
		}
		return find(limit, (group, c) -> base(c.number()).equalsIgnoreCase(print.number())
				&& (whole || group.code().equalsIgnoreCase(print.setCode())));
	}

	private List<ExternalHit> find(int limit, java.util.function.BiPredicate<Group, Light> matches) {
		List<ExternalHit> hits = new ArrayList<>();
		int loads = 0;
		for (Group g : groups()) {
			List<Light> cards = index.get(g.id());
			if (cards == null && loads < SEARCH_GROUPS) {
				loads++;
				full(g);
				cards = index.get(g.id());
			}
			for (Light c : cards == null ? List.<Light>of() : cards) {
				if (matches.test(g, c)) {
					hits.add(new ExternalHit(c.id(), c.name(), g.released() == null ? null : g.released().getYear(), c.image(),
							List.of(game.sealed() ? g.name() : g.name() + " #" + c.number()), g.name(),
							game.sealed() ? null : c.number()));
					if (hits.size() >= Math.clamp(limit, 1, 50)) {
						return hits;
					}
				}
			}
		}
		return hits;
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		Map<Integer, Group> known = groups().stream().collect(Collectors.toMap(Group::id, g -> g));
		Double euros = rates.rate("USD", "EUR");
		List<ExternalRecord> out = new ArrayList<>();
		for (String id : new LinkedHashSet<>(externalIds)) {
			Matcher m = ID.matcher(id == null ? "" : id);
			Group group = m.matches() ? known.get(Integer.valueOf(m.group(1))) : null;
			if (group != null) {
				Full all = full(group);
				Card card = all.cards().get(id);
				if (card != null) {
					BigDecimal price = all.prices().get(id);
					out.add(game.sealed() ? sealed(group, card, price, euros) : toRecord(group, card, price, euros));
				}
			}
		}
		return out;
	}

	/** Todas las cartas, de la edición más nueva a la más antigua. */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		List<String> ids = new ArrayList<>();
		for (Group g : groups()) {
			if (ids.size() >= limit) {
				break;
			}
			ids.addAll(full(g).cards().keySet());
		}
		return ids.stream().limit(limit).toList();
	}

	/**
	 * Todas: los precios cambian cada día, y lo que sigue igual se salta por su huella. Si se tiene el
	 * catálogo entero, también las que han salido desde entonces.
	 */
	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		if (externalIds.isEmpty()) {
			return List.of();
		}
		Set<String> known = new HashSet<>(externalIds);
		List<String> all = popular(credentials, Integer.MAX_VALUE);
		List<String> mine = all.stream().filter(known::contains).toList();
		return mine.size() >= all.size() * 0.8 ? all : mine;
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	// --- Catálogo ------------------------------------------------------------------------------

	private Collection<Group> groups() {
		Groups current = groups;
		if (current == null || !fresh(current.at())) {
			synchronized (this) {
				if (groups == null || !fresh(groups.at())) {
					groups = new Groups(loadGroups(), clock.instant());
				}
				current = groups;
			}
		}
		return current.byId().values();
	}

	private boolean fresh(Instant at) {
		return at.plus(CACHE).isAfter(clock.instant());
	}

	private Map<Integer, Group> loadGroups() {
		List<JsonNode> raw = new ArrayList<>();
		results("/groups").forEach(raw::add);
		// Por antigüedad en la fuente: el código de una edición no cambia cuando sale otra con el mismo
		raw.sort(Comparator.comparingInt(g -> g.path("groupId").asInt()));
		Set<String> codes = new HashSet<>();
		List<Group> list = new ArrayList<>();
		for (JsonNode g : raw) {
			int id = g.path("groupId").asInt();
			String name = text(g.path("name")).strip();
			String code = text(g.path("abbreviation")).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
			if (code.isEmpty() || code.length() > 10 || !codes.add(code)) {
				code = "G" + id;
				codes.add(code);
			}
			boolean promo = name.toLowerCase(Locale.ROOT).contains("promo");
			list.add(new Group(id, cut(name, 200), code, ConnectorHttp.day(text(g.path("publishedOn"))), promo));
		}
		list.sort(Comparator.comparing(Group::released, Comparator.nullsLast(Comparator.reverseOrder()))
			.thenComparing(Group::id, Comparator.reverseOrder()));
		Map<Integer, Group> out = new LinkedHashMap<>();
		list.forEach(g -> out.put(g.id(), g));
		return out;
	}

	private Full full(Group group) {
		synchronized (recent) {
			Full cached = recent.get(group.id());
			if (cached != null && fresh(cached.at())) {
				return cached;
			}
			Full loaded = load(group);
			recent.remove(group.id());
			recent.put(group.id(), loaded);
			while (recent.size() > FULL_GROUPS) {
				recent.remove(recent.keySet().iterator().next());
			}
			index.put(group.id(), loaded.cards()
				.values()
				.stream()
				.map(c -> new Light(c.id(), c.name(), c.number(), c.image()))
				.toList());
			return loaded;
		}
	}

	private Full load(Group group) {
		List<Card> raw = new ArrayList<>();
		for (JsonNode p : results("/" + group.id() + "/products")) {
			Map<String, String> data = new LinkedHashMap<>();
			p.path("extendedData").forEach(e -> data.put(text(e.path("name")), text(e.path("value"))));
			String number = number(data.get("Number"));
			// Los guiones de una carta separan su número; los de un producto son de su nombre
			String name = game.sealed() ? text(p.path("name")).strip() : name(text(p.path("name")), data.get("Number"));
			if (game.sealed()) {
				if (number == null && SealedProducts.sealed(name, data)) {
					raw.add(new Card(group.id() + "-" + p.path("productId").asInt(), name, "",
							blankToNull(text(p.path("imageUrl")).replace("_200w.", "_400w.")), data));
				}
			}
			else if (number != null && !name.isEmpty()) {
				raw.add(new Card(group.id() + "-" + p.path("productId").asInt(), name, number,
						blankToNull(text(p.path("imageUrl")).replace("_200w.", "_400w.")), data));
			}
		}
		if (game.sealed()) {
			Map<String, Card> products = new LinkedHashMap<>();
			raw.forEach(c -> products.put(c.id(), c));
			return new Full(products, products.isEmpty() ? Map.of() : prices(group), clock.instant());
		}
		// La misma carta con otro dibujo lleva el mismo número: la normal se lo queda y las demás, un sufijo
		raw.sort(Comparator.comparing((Card c) -> c.name().contains("("))
			.thenComparing(c -> Integer.valueOf(c.id().substring(c.id().indexOf('-') + 1))));
		Map<String, Integer> seen = new HashMap<>();
		Map<String, Card> cards = new LinkedHashMap<>();
		raw.stream().map(c -> {
			int n = seen.merge(c.number(), 1, Integer::sum);
			return n == 1 ? c : new Card(c.id(), c.name(), c.number() + "_" + n, c.image(), c.data());
		}).sorted(Comparator.comparing((Card c) -> c.number().contains("_")).thenComparing(c -> padded(c.number())))
			.forEach(c -> cards.put(c.id(), c));
		return new Full(cards, cards.isEmpty() ? Map.of() : prices(group), clock.instant());
	}

	/** El de la versión normal y, si solo la hay brillante, el más bajo de las que haya. */
	private Map<String, BigDecimal> prices(Group group) {
		Map<String, BigDecimal> normal = new HashMap<>();
		Map<String, BigDecimal> other = new HashMap<>();
		for (JsonNode p : results("/" + group.id() + "/prices")) {
			if (p.path("marketPrice").isNumber()) {
				String id = group.id() + "-" + p.path("productId").asInt();
				BigDecimal price = BigDecimal.valueOf(p.path("marketPrice").asDouble());
				(text(p.path("subTypeName")).equals("Normal") ? normal : other).merge(id, price, BigDecimal::min);
			}
		}
		other.putAll(normal);
		return other;
	}

	private Iterable<JsonNode> results(String path) {
		JsonNode answer = http.get("/" + game.category() + path, Map.of());
		if (answer == null || !answer.path("results").isArray()) {
			throw new ConnectorException("TCGCSV did not answer " + path, false);
		}
		return answer.path("results");
	}

	// --- Traducción ----------------------------------------------------------------------------

	private ExternalRecord sealed(Group group, Card product, BigDecimal price, Double euros) {
		Map<String, Object> attributes = new LinkedHashMap<>();
		attributes.put("game", section());
		attributes.put("kind", SealedProducts.kind(product.name()));
		attributes.put("set", group.name());
		attributes.put("setCode", group.code());
		attributes.put("year", CardTraits.year(group.released()));
		attributes.put("marketPrice", euros(price, euros));
		String text = first(product.data(), "CardText", "Description", "OracleText");
		return new ExternalRecord(product.id(), null, null, null, null, cut(product.name(), 300),
				text == null ? null : cut(plain(text.replace("\r\n", "\n")), 4000), group.promo() ? null : group.released(),
				attributes, product.image(), List.of());
	}

	/** En dólares: se guarda en euros, como el de los demás juegos. */
	private static Map<String, Object> euros(BigDecimal price, Double euros) {
		return euros == null || price == null ? null
				: CardTraits.euros(price.multiply(BigDecimal.valueOf(euros)).setScale(2, RoundingMode.HALF_UP).toPlainString());
	}

	private ExternalRecord toRecord(Group group, Card card, BigDecimal price, Double euros) {
		Map<String, String> d = card.data();
		Map<String, Object> attributes = new LinkedHashMap<>();
		attributes.put("game", section());
		attributes.put("set", group.name());
		attributes.put("setCode", group.code());
		attributes.put("collectorNumber", card.number());
		attributes.put("year", CardTraits.year(group.released()));
		String printed = first(d, "Rarity");
		List<String> rarity = printed == null ? null : RARITIES.get(printed.toLowerCase(Locale.ROOT));
		attributes.put("rarity", printed == null ? null : rarity == null ? "SPECIAL" : rarity.getFirst());
		attributes.put("rarityDetail", rarity == null ? cut(printed, 60) : rarity.getLast());
		String type = first(d, "CardType", "Card Type");
		attributes.put("category", categories(type));
		attributes.put("colors", parts(first(d, "Color", "ActivationEnergy")).stream()
			.map(c -> COLORS.get(c.toLowerCase(Locale.ROOT)))
			.filter(Objects::nonNull)
			.distinct()
			.toList());
		attributes.put("ink", codes(first(d, "InkType")));
		attributes.put("aspect", codes(first(d, "Aspect")));
		attributes.put("domain", codes(first(d, "Domain")).stream().filter(c -> !c.equals("NONE")).toList());
		attributes.put("cardClass", CardTraits.values(parts(first(d, "Class")), 60, 6));
		attributes.put("franchise", cut(first(d, "Property", "SeriesName"), 200));
		List<String> subtypes = new ArrayList<>();
		for (String key : List.of("Classification", "DigimonType", "Traits", "Tag", "Character Traits", "Trait", "Affinities",
				"Talent", "CardSubType")) {
			subtypes.addAll(parts(d.get(key)));
		}
		attributes.put("subtypes", CardTraits.values(subtypes, 60, 12));
		attributes.put("level", digits(first(d, "LevelLv", "Level"), 3));
		String cost = digits(first(d, "Cost Ink", "PlayCost", "Cost", "Energy Cost", "RequiredEnergy"), 3);
		attributes.put("cost", cost);
		Integer power = integer(first(d, "Strength", "DigimonPowerDP", "Power", "Might", "Attack Points", "BattlePointBP"));
		attributes.put("power", power);
		Integer defense = integer(first(d, "Willpower", "HP", "Hit Points", "Defense Value"));
		attributes.put("defense", defense);
		String name = card.name().toLowerCase(Locale.ROOT);
		Set<String> treatment = new LinkedHashSet<>();
		int from = name.indexOf('(');
		TREATMENTS.forEach((word, code) -> {
			if (from >= 0 && name.indexOf(word, from) >= 0) {
				treatment.add(code);
			}
		});
		if (group.promo()) {
			treatment.add("EVENT");
		}
		attributes.put("treatment", List.copyOf(treatment));
		attributes.put("cardType", type == null ? null : cut(line(type, cost, power, defense), 200));
		attributes.put("marketPrice", euros(price, euros));
		String text = d.get("Description");
		// Las promos llevan la fecha en que la fuente las dio de alta, no la de salida
		return new ExternalRecord(card.id(), null, null, null, null, cut(card.name(), 300),
				text == null ? null : cut(plain(text.replace("\r\n", "\n")), 4000), group.promo() ? null : group.released(), attributes,
				card.image(), List.of());
	}

	/** «Character — Cost 5 · Power 4 · Defense 3». */
	private static String line(String type, String cost, Integer power, Integer defense) {
		List<String> parts = new ArrayList<>();
		if (cost != null) {
			parts.add("Cost " + cost);
		}
		if (power != null) {
			parts.add("Power " + power);
		}
		if (defense != null) {
			parts.add("Defense " + defense);
		}
		String kind = type.replace(";", " / ");
		return parts.isEmpty() ? kind : kind + " — " + String.join(" · ", parts);
	}

	static List<String> categories(String type) {
		Set<String> out = new LinkedHashSet<>();
		for (String part : parts(type)) {
			String words = part.toLowerCase(Locale.ROOT);
			CATEGORIES.entrySet()
				.stream()
				.filter(c -> words.equals(c.getKey()) || words.endsWith(" " + c.getKey()))
				.findFirst()
				.ifPresent(c -> out.add(c.getValue()));
		}
		return List.copyOf(out);
	}

	/** «74/207» → 74, «BT26-033 SR» → BT26-033, «T05 // T06» → T05, «UE24BT/REZ-1-011» → REZ-1-011. */
	static String number(String raw) {
		String n = raw == null ? "" : raw.split("//")[0].strip();
		n = n.isEmpty() ? n : n.split("\\s+")[0];
		int slash = n.indexOf('/');
		if (slash > 0) {
			n = n.indexOf('-', slash) > 0 ? n.substring(slash + 1) : n.substring(0, slash);
		}
		n = n.replaceAll("[^A-Za-z0-9*+-]", "").replaceFirst("^0+(?=\\d)", "");
		return n.isEmpty() ? null : cut(n, 16);
	}

	/** Sin el número que la fuente añade: «Son Goten - ST01-001», «Puck (002)». */
	static String name(String raw, String number) {
		String n = number == null ? "" : number.strip();
		return raw.replace(" - " + n, "")
			.replace(" (" + n + ")", "")
			.replaceAll("\\s*\\(\\d{2,3}\\)", "")
			.replaceAll("\\s+", " ")
			.strip();
	}

	/** El número sin el sufijo de versión. */
	private static String base(String number) {
		int at = number.indexOf('_');
		return at < 0 ? number : number.substring(0, at);
	}

	private static String padded(String number) {
		Matcher m = Pattern.compile("\\d+").matcher(number);
		return m.replaceAll(r -> "0".repeat(Math.max(0, 5 - r.group().length())) + r.group());
	}

	/** La fuente separa con «;», «/» o entre paréntesis: «Shaman/TS», «(Orb) (Zeon)». */
	static List<String> parts(String raw) {
		return raw == null ? List.of()
				: Arrays.stream(raw.split("[;/]|\\)\\s*\\("))
					.map(s -> s.replaceAll("^\\s*\\(|\\)\\s*$", "").strip())
					.filter(s -> !s.isEmpty() && !s.equals("-"))
					.distinct()
					.toList();
	}

	private static List<String> codes(String raw) {
		return parts(raw).stream().map(s -> s.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]+", "_")).toList();
	}

	private static String first(Map<String, String> data, String... keys) {
		for (String k : keys) {
			String v = blankToNull(data.getOrDefault(k, "").strip());
			if (v != null) {
				return v;
			}
		}
		return null;
	}

	private static String digits(String raw, int max) {
		Matcher m = Pattern.compile("^(\\d{1," + max + "})(?!\\d)").matcher(raw == null ? "" : raw);
		return m.find() ? m.group(1) : null;
	}

	private static Integer integer(String raw) {
		String n = digits(raw, 6);
		return n == null || Integer.parseInt(n) > 100_000 ? null : Integer.valueOf(n);
	}

	private static String normalize(String s) {
		return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
			.replaceAll("\\p{M}+", "")
			.toLowerCase(Locale.ROOT)
			.replaceAll("[^a-z0-9-]+", " ")
			.strip();
	}

}
