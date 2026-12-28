package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

import org.springframework.stereotype.Component;

import com.hobbycenter.shared.pricing.ExchangeRates;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conector de One Piece con OPTCG API (sin clave; ADR-230). La fuente no deja buscar ni pedir varias
 * cartas a la vez, pero da su catálogo entero en tres respuestas (colecciones, mazos y promos): se
 * guarda unas horas en memoria y de ahí sale todo. Cada item es una impresión: la normal, la de arte
 * alternativo, la reimpresión… No da fechas de salida, así que las cartas no llevan año. Las fotos que da
 * mal o no da salen de {@link OnePieceImages}.
 */
@Component
class OptcgConnector implements CatalogConnector {

	static final String CODE = "OPTCG";

	private static final Duration CACHE = Duration.ofHours(6);

	/** Las promos se numeran como la carta de la que salen: en una colección propia no se mezclan con ella. */
	static final String PROMOS = "PROMO";

	private static final Map<String, String> COLORS = Map.of("red", "R", "blue", "U", "green", "G", "yellow", "Y",
			"purple", "P", "black", "B");

	private static final Map<String, String> CATEGORIES = Map.of("leader", "LEADER", "character", "CHARACTER", "event",
			"EVENT", "stage", "STAGE");

	/** Código impreso → cómo se llama y a qué rareza de los demás juegos equivale. */
	private static final Map<String, List<String>> RARITIES = Map.of("C", List.of("COMMON", "Common"), "UC",
			List.of("UNCOMMON", "Uncommon"), "R", List.of("RARE", "Rare"), "SR", List.of("RARE", "Super Rare"), "SEC",
			List.of("MYTHIC", "Secret Rare"), "L", List.of("SPECIAL", "Leader"), "TR",
			List.of("SPECIAL", "Treasure Rare"), "PR", List.of("SPECIAL", "Promo"), "P", List.of("SPECIAL", "Promo"));

	private static final Set<String> STRIKES = Set.of("SLASH", "STRIKE", "RANGED", "SPECIAL", "WISDOM");

	/** «_p2», «_r1», «-pr1»: el sufijo de una impresión distinta de la normal. */
	private static final Pattern VARIANT = Pattern.compile("[_-](p|r|pr)(\\d{1,2})(?:_[A-Za-z0-9]+)?(?:\\.jpg)?$",
			Pattern.CASE_INSENSITIVE);

	private static final Pattern NUMBER = Pattern.compile("((?:OP|ST|EB|PRB)\\d{2}-\\d{3}|P-\\d{3})");

	private final ConnectorHttp http;

	private final OnePieceImages images;

	private final ExchangeRates rates;

	private final Clock clock;

	private volatile Catalog catalog;

	/** Una carta ya limpia. {@code number} es el que lleva impreso («OP01-077»); {@code image}, su foto o null. */
	record Card(String id, String name, String number, String variant, String setCode, String set, String image,
			JsonNode data) {

		/** Distinto en cada impresión de la misma carta: «OP01-077_p1». */
		String collectorNumber() {
			return number + variant;
		}

	}

	private record Catalog(Map<String, Card> cards, Set<String> crews, Instant at) {
	}

	OptcgConnector(IntegrationProperties props, JsonMapper json, Clock clock, ExchangeRates rates) {
		this.http = new ConnectorHttp("OPTCG API", props.optcg(), props.userAgent(), json, clock);
		this.images = new OnePieceImages(new ConnectorHttp("TCGCSV", props.tcgcsv(), props.userAgent(), json, clock));
		this.rates = rates;
		this.clock = clock;
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public String section() {
		return "ONE_PIECE";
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
		catalog = null;
		if (catalog().cards().isEmpty()) {
			throw new ConnectorException("OPTCG API returned no cards", false);
		}
	}

	/** Todas las palabras, en el nombre, el número o la colección; primero las impresiones normales. */
	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		String[] words = normalize(cleanQuery(q)).split(" ");
		if (words.length == 0 || words[0].isEmpty()) {
			return List.of();
		}
		return hits(catalog().cards().values().stream().filter(c -> {
			String in = normalize(c.name() + " " + c.number() + " " + c.set() + " " + c.setCode());
			return java.util.Arrays.stream(words).allMatch(in::contains);
		}).sorted(Comparator.comparing((Card c) -> !c.variant().isEmpty())).toList(), limit);
	}

	/** El número impreso identifica la carta («OP01-077»); sus versiones, por el dibujo. */
	@Override
	public List<ExternalHit> searchPrint(Map<String, String> credentials, PrintRef print, int limit) {
		if (print.number() == null) {
			return List.of();
		}
		return hits(catalog().cards().values().stream().filter(c -> c.number().equalsIgnoreCase(print.number())).toList(),
				limit);
	}

	private static List<ExternalHit> hits(List<Card> cards, int limit) {
		return cards.stream()
			.limit(Math.clamp(limit, 1, 50))
			.map(c -> new ExternalHit(c.id(), c.name(), null, c.image(), List.of(c.set() + " #" + c.collectorNumber()),
					c.set(), c.collectorNumber()))
			.toList();
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		Catalog all = catalog();
		Double euros = rates.rate("USD", "EUR");
		return externalIds.stream()
			.distinct()
			.map(all.cards()::get)
			.filter(java.util.Objects::nonNull)
			.map(c -> toRecord(c, all.crews(), euros))
			.toList();
	}

	/** Todo el catálogo: las colecciones de la más nueva a la más antigua, después los mazos y las promos. */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		return catalog().cards().keySet().stream().limit(limit).toList();
	}

	/**
	 * Todas: ya están en memoria y las que no han cambiado se saltan por su huella. Si se tiene el catálogo
	 * entero, también las que han salido desde entonces.
	 */
	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		Map<String, Card> cards = catalog().cards();
		List<String> known = externalIds.stream().filter(cards::containsKey).toList();
		return known.size() >= cards.size() * 0.8 ? List.copyOf(cards.keySet()) : known;
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	// --- Catálogo ------------------------------------------------------------------------------

	private Catalog catalog() {
		Catalog current = catalog;
		if (current != null && current.at().plus(CACHE).isAfter(clock.instant())) {
			return current;
		}
		synchronized (this) {
			if (catalog == null || !catalog.at().plus(CACHE).isAfter(clock.instant())) {
				catalog = load();
			}
			return catalog;
		}
	}

	private Catalog load() {
		List<JsonNode> cards = new ArrayList<>();
		for (String path : List.of("/allSetCards/", "/allSTCards/")) {
			array(path).forEach(cards::add);
		}
		Set<JsonNode> promos = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		array("/allPromos/").forEach(c -> {
			cards.add(c);
			promos.add(c);
		});
		Map<String, String> setNames = setNames(cards, promos);
		List<Card> clean = new ArrayList<>();
		Set<String> ids = new HashSet<>();
		Set<String> crews = new HashSet<>();
		for (JsonNode c : cards) {
			Matcher number = NUMBER.matcher(text(c.path("card_set_id")).toUpperCase(Locale.ROOT));
			String name = name(text(c.path("card_name")));
			String imageId = text(c.path("card_image_id")).replaceAll("[^A-Za-z0-9_-]", "");
			if (!number.find() || name.isEmpty()) {
				continue;
			}
			String setCode = promos.contains(c) ? PROMOS : setCode(c);
			// Hay ids de imagen repetidos entre versiones: con el nombre no se confunden
			CRC32 crc = new CRC32();
			crc.update(text(c.path("card_name")).getBytes(StandardCharsets.UTF_8));
			String id = cut(imageId, 60) + "." + setCode + "." + Long.toHexString(crc.getValue());
			if (ids.add(id)) {
				clean.add(new Card(id, name, number.group(1), variant(c), setCode, setNames.getOrDefault(setCode, setCode),
						blankToNull(text(c.path("card_image"))), c));
				String types = value(c, "sub_types");
				if (types != null && types.contains(" / ")) {
					crews.addAll(List.of(types.split("\\s*/\\s*")));
				}
			}
		}
		clean.sort(Comparator.comparingInt((Card c) -> family(c.setCode()))
			.thenComparing(Card::setCode, Comparator.reverseOrder())
			.thenComparing((Card c) -> !c.variant().isEmpty())
			.thenComparing(Card::number)
			.thenComparing(Card::variant)
			// Con el mismo número, el limpio es para la normal: «Nico Robin» antes que «Nico Robin (Manga)»
			.thenComparing((Card c) -> c.name().endsWith(")"))
			.thenComparing(Card::id));
		clean = withPhotos(clean);
		// Dos versiones con el mismo sufijo («_p2» dos veces) o ninguno (promos): se distinguen con una letra
		Map<String, Card> out = new LinkedHashMap<>();
		Map<String, Integer> seen = new HashMap<>();
		for (Card c : clean) {
			int n = seen.merge(c.setCode() + "|" + c.collectorNumber(), 1, Integer::sum);
			out.put(c.id(), n == 1 ? c
					: new Card(c.id(), c.name(), c.number(), c.variant() + "_" + n, c.setCode(), c.set(), c.image(), c.data()));
		}
		return new Catalog(java.util.Collections.unmodifiableMap(out), Set.copyOf(crews), clock.instant());
	}

	/**
	 * Las versiones que comparten id de imagen llevan todas la foto de una de ellas, y muchas promos no
	 * tienen (ADR-356): esas, con la de TCGplayer. Si no la encuentra, la normal se queda con la suya y las
	 * demás, sin foto: mejor que la de otra carta.
	 */
	private List<Card> withPhotos(List<Card> cards) {
		Map<String, Set<String>> sharing = new HashMap<>();
		cards.forEach(c -> sharing.computeIfAbsent(imageKey(c), k -> new HashSet<>()).add(c.name()));
		java.util.function.Predicate<Card> doubtful = c -> c.image() == null || sharing.get(imageKey(c)).size() > 1;
		Map<String, Map<String, String>> photos = images
			.load(cards.stream().filter(doubtful).map(Card::setCode).collect(java.util.stream.Collectors.toSet()));
		return cards.stream().map(c -> {
			if (!doubtful.test(c)) {
				return c;
			}
			String own = photos.getOrDefault(c.setCode(), Map.of()).get(OnePieceImages.key(c.number(), c.name()));
			String image = own != null ? own : c.name().endsWith(")") ? null : c.image();
			return new Card(c.id(), c.name(), c.number(), c.variant(), c.setCode(), c.set(), image, c.data());
		}).toList();
	}

	private static String imageKey(Card c) {
		return c.setCode() + "|" + c.number() + "|" + text(c.data().path("card_image_id"));
	}

	private Iterable<JsonNode> array(String path) {
		JsonNode all = http.get(path, Map.of());
		if (all == null || !all.isArray()) {
			throw new ConnectorException("OPTCG API did not answer " + path, false);
		}
		return all;
	}

	private static int family(String setCode) {
		return setCode.startsWith("OP") ? 0 : setCode.startsWith("EB") || setCode.startsWith("PRB") ? 1
				: setCode.startsWith("ST") ? 2 : 3;
	}

	/** «OP-01» y «OP14-EB04» → OP01 y OP14EB04. */
	private static String setCode(JsonNode c) {
		String code = text(c.path("set_id")).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
		return code.isEmpty() ? PROMOS : cut(code, 10);
	}

	/**
	 * Un nombre por colección: el que más se repite (alguna carta trae el de otra) y, si solo cambia
	 * un signo («Kamis» y «Kami's»), el que lo lleva.
	 */
	private static Map<String, String> setNames(List<JsonNode> cards, Set<JsonNode> promos) {
		Map<String, Map<String, Integer>> counts = new HashMap<>();
		for (JsonNode c : cards) {
			String name = text(c.path("set_name")).strip();
			if (!name.isEmpty()) {
				counts.computeIfAbsent(promos.contains(c) ? PROMOS : setCode(c), k -> new HashMap<>())
					.merge(name, 1, Integer::sum);
			}
		}
		Map<String, String> out = new HashMap<>();
		counts.forEach((code, names) -> {
			String most = names.entrySet()
				.stream()
				.max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
				.orElseThrow()
				.getKey();
			String plain = normalize(most).replace(" ", "");
			out.put(code, cut(names.keySet()
				.stream()
				.filter(n -> normalize(n).replace(" ", "").equals(plain))
				.max(Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder()))
				.orElse(most), 200));
		});
		return out;
	}

	private static String variant(JsonNode c) {
		for (String field : List.of("card_image_id", "card_set_id", "card_image")) {
			String v = text(c.path(field));
			Matcher m = VARIANT.matcher(v.substring(v.lastIndexOf('/') + 1));
			if (m.find()) {
				return "_" + m.group(1).toLowerCase(Locale.ROOT) + m.group(2);
			}
		}
		return "";
	}

	/** Sin el número que la fuente añade: «Izo (OP01-033) (Full Art)» → «Izo (Full Art)». */
	static String name(String raw) {
		return raw.replaceAll("\\s*\\((?:(?:OP|ST|EB|PRB)\\d{2}-|P-)?\\d{3}\\)", "")
			.replaceAll("\\s+-\\s+(?:(?:OP|ST|EB|PRB)\\d{2}|P)-\\d{3}\\b", "")
			.replaceAll("\\s+", " ")
			.strip();
	}

	// --- Traducción ----------------------------------------------------------------------------

	private ExternalRecord toRecord(Card card, Set<String> crews, Double euros) {
		JsonNode c = card.data();
		Map<String, Object> attributes = new LinkedHashMap<>();
		attributes.put("game", section());
		attributes.put("set", card.set());
		attributes.put("setCode", card.setCode());
		attributes.put("collectorNumber", cut(card.collectorNumber(), 20));
		List<String> rarity = RARITIES.get(text(c.path("rarity")).toUpperCase(Locale.ROOT));
		attributes.put("rarity", rarity == null ? null : rarity.getFirst());
		attributes.put("rarityDetail", rarity == null ? null : rarity.getLast());
		String category = CATEGORIES.get(text(c.path("card_type")).toLowerCase(Locale.ROOT));
		attributes.put("category", category == null ? List.of() : List.of(category));
		Set<String> colors = new java.util.LinkedHashSet<>();
		for (String word : text(c.path("card_color")).toLowerCase(Locale.ROOT).split("[^a-z]+")) {
			if (COLORS.containsKey(word)) {
				colors.add(COLORS.get(word));
			}
		}
		attributes.put("colors", List.copyOf(colors));
		List<String> strikes = java.util.Arrays.stream(text(c.path("attribute")).toUpperCase(Locale.ROOT).split("[^A-Z]+"))
			.filter(STRIKES::contains)
			.distinct()
			.toList();
		attributes.put("strikeType", strikes);
		attributes.put("crew", crew(value(c, "sub_types"), crews));
		Integer cost = number(c, "card_cost");
		attributes.put("cost", cost == null ? null : cost.toString());
		Integer power = number(c, "card_power");
		attributes.put("power", power);
		Integer counter = number(c, "counter_amount");
		attributes.put("counter", counter == null || counter == 0 ? null : counter.toString());
		attributes.put("treatment", treatment(card, c));
		attributes.put("cardType", cut(cardType(c, category, strikes, cost, power, counter), 200));
		// El precio es el de TCGplayer, en dólares: se guarda en euros, como el de los demás juegos
		JsonNode price = c.path("market_price");
		attributes.put("marketPrice", euros == null || !price.isNumber() ? null
				: CardTraits.euros(BigDecimal.valueOf(price.asDouble() * euros).setScale(2, RoundingMode.HALF_UP).toPlainString()));
		return new ExternalRecord(card.id(), null, null, null, null, cut(card.name(), 300), value(c, "card_text"), null,
				attributes, card.image(), List.of());
	}

	/** «Character — Strike · Cost 5 · Power 6000 · Counter 1000». */
	private static String cardType(JsonNode c, String category, List<String> strikes, Integer cost, Integer power,
			Integer counter) {
		if (category == null) {
			return null;
		}
		List<String> parts = new ArrayList<>();
		strikes.forEach(s -> parts.add(s.charAt(0) + s.substring(1).toLowerCase(Locale.ROOT)));
		Integer life = number(c, "life");
		if (life != null) {
			parts.add("Life " + life);
		}
		if (cost != null) {
			parts.add("Cost " + cost);
		}
		if (power != null) {
			parts.add("Power " + power);
		}
		if (counter != null && counter > 0) {
			parts.add("Counter " + counter);
		}
		String type = category.charAt(0) + category.substring(1).toLowerCase(Locale.ROOT);
		return parts.isEmpty() ? type : type + " — " + String.join(" · ", parts);
	}

	private static List<String> treatment(Card card, JsonNode c) {
		String name = card.name().toLowerCase(Locale.ROOT);
		List<String> out = new ArrayList<>();
		Map<String, String> words = new LinkedHashMap<>();
		words.put("alternate art", "ALTERNATE_ART");
		words.put("(parallel", "PARALLEL");
		words.put("full art", "FULL_ART");
		words.put("(manga", "MANGA");
		words.put("(sp)", "SP");
		words.put("(spr)", "SP");
		words.put("wanted", "WANTED");
		words.put("foil", "SPECIAL_FOIL");
		words.put("reprint", "REPRINT");
		words.forEach((word, code) -> {
			if (name.contains(word) && !out.contains(code)) {
				out.add(code);
			}
		});
		if (card.variant().startsWith("_r") && !out.contains("REPRINT")) {
			out.add("REPRINT");
		}
		if (card.setCode().equals(PROMOS)) {
			out.add("EVENT");
		}
		return out;
	}

	/**
	 * Bandas y tipos: la fuente a veces los separa con « / » y a veces solo con espacios («Supernovas
	 * Straw Hat Crew»). Se parten con los que ya se conocen; si no encajan, queda entero.
	 */
	static List<String> crew(String raw, Set<String> known) {
		if (raw == null) {
			return List.of();
		}
		if (raw.contains(" / ")) {
			return distinct(List.of(raw.split("\\s*/\\s*")));
		}
		List<String> out = new ArrayList<>();
		String[] words = raw.split("\\s+");
		for (int from = 0; from < words.length;) {
			int to = words.length;
			while (to > from && !known.contains(join(words, from, to))) {
				to--;
			}
			if (to == from) {
				return distinct(List.of(raw));
			}
			out.add(join(words, from, to));
			from = to;
		}
		return distinct(out);
	}

	private static List<String> distinct(List<String> crews) {
		return crews.stream().map(String::strip).filter(s -> !s.isEmpty() && s.length() <= 80).distinct().limit(8).toList();
	}

	private static String join(String[] words, int from, int to) {
		return String.join(" ", java.util.Arrays.copyOfRange(words, from, to));
	}

	/** Texto del campo; la fuente escribe «NULL», «?» o «N/A» cuando no lo sabe. */
	private static String value(JsonNode c, String field) {
		String v = blankToNull(text(c.path(field)).strip());
		return v == null || v.equalsIgnoreCase("null") || v.equals("?") || v.equalsIgnoreCase("n/a") ? null : v;
	}

	/** Solo si es una cifra: en algunas cartas la fuente trae las columnas corridas. */
	private static Integer number(JsonNode c, String field) {
		String v = text(c.path(field)).strip();
		return v.matches("\\d{1,6}") ? Integer.valueOf(v) : null;
	}

	private static String normalize(String s) {
		return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFD)
			.replaceAll("\\p{M}+", "")
			.toLowerCase(Locale.ROOT)
			.replaceAll("[^a-z0-9-]+", " ")
			.strip();
	}

}
