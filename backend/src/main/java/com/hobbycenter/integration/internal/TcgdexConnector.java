package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.blankToNull;
import static com.hobbycenter.integration.internal.ConnectorHttp.cleanQuery;
import static com.hobbycenter.integration.internal.ConnectorHttp.cut;
import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Conector de Pokémon con TCGdex (v2, sin clave; ADR-131). Cada carta es una impresión
 * ({@code swsh3-136}), con el nombre también en español. Las cartas de Pokémon TCG Pocket quedan
 * fuera: solo existen en el juego del móvil. La carta no trae la fecha ni el código de su
 * colección, así que las colecciones se guardan unas horas en memoria.
 */
@Component
class TcgdexConnector implements CatalogConnector {

	static final String CODE = "TCGDEX";

	private static final Duration CACHE = Duration.ofHours(6);

	/** A partir de aquí compensa pedir de una vez los nombres en español de todas las cartas. */
	private static final int MANY = 10;

	/** Colecciones que se revisan en cada sincronización: las nuevas reciben imágenes y correcciones. */
	private static final int RECENT_DAYS = 180;

	private final ConnectorHttp http;

	private final Clock clock;

	private final Map<String, Cached<?>> cache = new ConcurrentHashMap<>();

	private record Cached<T>(T value, Instant at) {
	}

	private record SetRef(String id, String name, int official) {
	}

	private record SetDetail(String name, String code, LocalDate released, Map<String, String> cardsByNumber) {
	}

	private record Localized(String name, String image) {
	}

	TcgdexConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		this.http = new ConnectorHttp("TCGdex", props.tcgdex(), props.userAgent(), json, clock);
		this.clock = clock;
	}

	@Override
	public String section() {
		return "POKEMON";
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public boolean livePrices() {
		return true;
	}

	@Override
	public List<String> credentialKeys() {
		return List.of();
	}

	/** Pide lo mismo que una importación: la lista de colecciones y una de ellas con sus cartas. */
	@Override
	public void test(Map<String, String> credentials) {
		cache.clear();
		List<SetRef> sets = sets();
		if (sets.isEmpty() || set(sets.getLast().id()) == null) {
			throw new ConnectorException("TCGdex returned no sets", false);
		}
	}

	@Override
	public List<ExternalHit> search(Map<String, String> credentials, Map<String, Object> mapping, String q, int limit) {
		String clean = cleanQuery(q).replaceAll("[:()*|]", " ").strip();
		if (clean.isEmpty()) {
			return List.of();
		}
		List<ExternalHit> hits = hits(http.get("/en/cards?name=like:" + encode(clean), Map.of()), limit);
		// Nombre en español («Entrenador…», «Energía…»)
		return hits.isEmpty() ? hits(http.get("/es/cards?name=like:" + encode(clean), Map.of()), limit) : hits;
	}

	/** Número dentro de la colección con ese código; si no se conoce, en las que tienen ese total. */
	@Override
	public List<ExternalHit> searchPrint(Map<String, String> credentials, PrintRef print, int limit) {
		if (print.number() == null) {
			return List.of();
		}
		Set<String> known = new HashSet<>(sets().stream().map(SetRef::id).toList());
		List<String> candidates = new ArrayList<>();
		if (print.setCode() != null) {
			JsonNode found = http.get("/en/sets?abbreviation.official=eq:" + encode(print.setCode()), Map.of());
			if (found != null) {
				found.forEach(s -> candidates.add(text(s.path("id"))));
			}
			candidates.retainAll(known);
		}
		if (candidates.isEmpty() && print.total() != null) {
			sets().stream().filter(s -> s.official() == print.total()).map(SetRef::id).limit(8).forEach(candidates::add);
		}
		List<ExternalHit> hits = new ArrayList<>();
		for (String setId : candidates) {
			SetDetail set = set(setId);
			String id = set == null ? null : set.cardsByNumber().get(number(print.number()).toUpperCase(Locale.ROOT));
			JsonNode card = id == null || hits.size() >= limit ? null : http.get("/en/cards/" + id, Map.of());
			if (card != null) {
				hits.add(hit(card, set.name(), set.released() == null ? null : set.released().getYear()));
			}
		}
		return hits;
	}

	/** De las colecciones más recientes a las más antiguas. */
	private List<ExternalHit> hits(JsonNode cards, int limit) {
		if (cards == null) {
			return List.of();
		}
		Map<String, List<JsonNode>> bySet = bySet(cards);
		List<ExternalHit> hits = new ArrayList<>();
		for (SetRef set : sets()) {
			for (JsonNode c : bySet.getOrDefault(set.id(), List.of())) {
				if (hits.size() < Math.clamp(limit, 1, 50)) {
					hits.add(hit(c, set.name(), null));
				}
			}
		}
		return hits;
	}

	private static ExternalHit hit(JsonNode c, String set, Integer year) {
		return new ExternalHit(text(c.path("id")), text(c.path("name")), year, image(text(c.path("image")), "low"),
				List.of(set + " #" + number(text(c.path("localId")))), set, number(text(c.path("localId"))));
	}

	@Override
	public List<ExternalRecord> fetch(Map<String, String> credentials, Map<String, Object> mapping,
			Collection<String> externalIds) {
		List<String> ids = externalIds.stream().filter(TcgdexConnector::valid).distinct().toList();
		Map<String, Localized> spanish = ids.size() >= MANY ? spanish() : null;
		List<ExternalRecord> records = new ArrayList<>();
		for (String id : ids) {
			JsonNode card = http.get("/en/cards/" + id, Map.of());
			if (card == null) {
				continue;
			}
			Localized es = spanish != null ? spanish.get(id) : localized(http.get("/es/cards/" + id, Map.of()));
			records.add(toRecord(card, set(text(card.path("set").path("id"))), es, mapping));
		}
		return records;
	}

	/** Todo el catálogo, de lo más reciente a lo más antiguo; las cartas que aún no tienen imagen, al final. */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		JsonNode cards = http.get("/en/cards", Map.of());
		return cards == null ? List.of() : ids(cards).stream().limit(limit).toList();
	}

	private List<String> ids(JsonNode cards) {
		Map<String, List<JsonNode>> bySet = bySet(cards);
		List<String> ids = new ArrayList<>();
		List<String> withoutImage = new ArrayList<>();
		for (SetRef set : sets()) {
			for (JsonNode c : bySet.getOrDefault(set.id(), List.of())) {
				(text(c.path("image")).isBlank() ? withoutImage : ids).add(text(c.path("id")));
			}
		}
		ids.addAll(withoutImage);
		return ids.stream().filter(TcgdexConnector::valid).distinct().toList();
	}

	/**
	 * Las cartas de las colecciones recientes: TCGdex no deja preguntar qué ha cambiado y mirar las
	 * más de 20 000 una a una no compensa. Las que no han cambiado se saltan por su huella. También las
	 * que aún no tienen imagen y, si se tiene el catálogo entero, las nuevas: a las colecciones de
	 * promos les salen cartas durante años (ADR-354).
	 */
	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		LocalDate from = since.atZone(ZoneOffset.UTC).toLocalDate().minusDays(RECENT_DAYS);
		Set<String> known = new HashSet<>(externalIds);
		Set<String> ids = new LinkedHashSet<>();
		externalIds.stream().filter(TcgdexConnector::valid).filter(id -> {
			SetDetail set = set(setOf(id));
			return set != null && set.released() != null && set.released().isAfter(from);
		}).forEach(ids::add);
		JsonNode cards = known.isEmpty() ? null : http.get("/en/cards", Map.of());
		if (cards != null) {
			cards.forEach(c -> {
				if (text(c.path("image")).isBlank() && known.contains(text(c.path("id")))) {
					ids.add(text(c.path("id")));
				}
			});
			List<String> all = ids(cards);
			if (all.stream().filter(known::contains).count() >= all.size() * 0.8) {
				all.stream().filter(id -> !known.contains(id)).forEach(ids::add);
			}
		}
		return List.copyOf(ids);
	}

	@Override
	public byte[] download(String url) {
		return http.download(url);
	}

	// --- Colecciones y nombres en español ------------------------------------------------------

	/** Colecciones de cartas de papel, de la más reciente a la más antigua. */
	private List<SetRef> sets() {
		return cached("sets", () -> {
			Set<String> digital = new HashSet<>();
			JsonNode pocket = http.get("/en/series/tcgp", Map.of());
			if (pocket != null) {
				pocket.path("sets").forEach(s -> digital.add(text(s.path("id"))));
			}
			List<SetRef> sets = new ArrayList<>();
			JsonNode all = http.get("/en/sets?sort:field=releaseDate&sort:order=DESC", Map.of());
			if (all != null) {
				for (JsonNode s : all) {
					if (!digital.contains(text(s.path("id")))) {
						sets.add(new SetRef(text(s.path("id")), text(s.path("name")),
								s.path("cardCount").path("official").asInt(0)));
					}
				}
			}
			return List.copyOf(sets);
		});
	}

	private SetDetail set(String id) {
		if (!id.matches("[A-Za-z0-9.-]{1,30}")) {
			return null;
		}
		return cached("set:" + id, () -> {
			JsonNode s = http.get("/en/sets/" + id, Map.of());
			if (s == null) {
				return null;
			}
			Map<String, String> cards = new HashMap<>();
			s.path("cards")
				.forEach(c -> cards.put(number(text(c.path("localId"))).toUpperCase(Locale.ROOT), text(c.path("id"))));
			return new SetDetail(text(s.path("name")), blankToNull(text(s.path("abbreviation").path("official"))),
					date(text(s.path("releaseDate"))), cards);
		});
	}

	/** Nombre e imagen en español de todas las cartas que los tienen. */
	private Map<String, Localized> spanish() {
		return cached("es", () -> {
			Map<String, Localized> names = new HashMap<>();
			JsonNode cards = http.get("/es/cards", Map.of());
			if (cards != null) {
				cards.forEach(c -> names.put(text(c.path("id")), localized(c)));
			}
			return names;
		});
	}

	private static Localized localized(JsonNode card) {
		return card == null ? null
				: new Localized(blankToNull(text(card.path("name"))), blankToNull(text(card.path("image"))));
	}

	/** Lo que falta (null) no se guarda: se vuelve a pedir. */
	@SuppressWarnings("unchecked")
	private <T> T cached(String key, Supplier<T> loader) {
		Cached<?> hit = cache.get(key);
		if (hit != null && hit.at().plus(CACHE).isAfter(clock.instant())) {
			return (T) hit.value();
		}
		T value = loader.get();
		if (value != null) {
			cache.put(key, new Cached<>(value, clock.instant()));
		}
		return value;
	}

	// --- Traducción ----------------------------------------------------------------------------

	private ExternalRecord toRecord(JsonNode c, SetDetail set, Localized es, Map<String, Object> mapping) {
		String id = text(c.path("id"));
		String name = text(c.path("name"));
		Map<String, Object> attributes = new LinkedHashMap<>();
		attributes.put("game", section());
		attributes.put("set", cut(blankToNull(text(c.path("set").path("name"))), 200));
		attributes.put("setCode",
				cut((set == null || set.code() == null ? setOf(id) : set.code()).toUpperCase(Locale.ROOT), 10));
		attributes.put("collectorNumber", cut(blankToNull(number(text(c.path("localId")))), 20));
		attributes.put("rarity", rarity(text(c.path("rarity")), mapping));
		// La rareza tal cual («Special illustration rare»): distingue las SAR (ADR-173)
		attributes.put("rarityDetail", rarityDetail(text(c.path("rarity"))));
		// Precio en Cardmarket: la tendencia y el más bajo (ADR-162)
		JsonNode cardmarket = c.path("pricing").path("cardmarket");
		attributes.put("marketPrice", CardTraits.euros(text(cardmarket.path("trend"))));
		attributes.put("marketPriceLow", CardTraits.euros(text(cardmarket.path("low"))));
		attributes.put("cardmarketId", CardTraits.product(text(cardmarket.path("idProduct"))));
		attributes.put("cardType", cut(blankToNull(cardType(c)), 200));
		attributes.put("artist", cut(blankToNull(text(c.path("illustrator"))), 200));
		// Para los filtros (ADR-139)
		attributes.put("year", CardTraits.year(set == null ? null : set.released()));
		attributes.put("category", CardTraits.pokemonCategory(text(c.path("category"))));
		attributes.put("pokemon", CardTraits.pokemon(name, "Pokemon".equals(text(c.path("category")))));
		List<String> types = new ArrayList<>();
		c.path("types").forEach(t -> types.add(text(t)));
		attributes.put("pokemonTypes", CardTraits.pokemonTypes(types));
		String effect = blankToNull(text(c.path("effect")));
		String image = blankToNull(text(c.path("image")));
		if (image == null && es != null) {
			image = es.image();
		}
		if (image != null) {
			image = image(image, "high");
		}
		else {
			image = PokemonImages.url(id);
			image = image == null ? PokemonImages.product(c) : image;
		}
		Map<String, String> titles = es == null || es.name() == null || es.name().equals(name) ? null
				: Map.of("es", es.name(), "en", name);
		return new ExternalRecord(id, http.api() + "/en/cards/" + id, instant(text(c.path("updated"))), null, null, name,
				effect == null ? blankToNull(text(c.path("description"))) : effect, set == null ? null : set.released(),
				attributes, image, List.of(), titles);
	}

	/** «Pokémon — Stage 2 · Fire», «Trainer — Item», «Energy — Special». */
	private static String cardType(JsonNode c) {
		String category = text(c.path("category"));
		String type = category.equals("Pokemon") ? "Pokémon" : category;
		for (String detail : List.of("stage", "trainerType", "energyType")) {
			String value = text(c.path(detail)).replaceAll("(?<=[a-z])(?=\\d)", " ");
			if (!value.isBlank()) {
				type += " — " + value;
				break;
			}
		}
		List<String> energies = new ArrayList<>();
		c.path("types").forEach(t -> energies.add(text(t)));
		return energies.isEmpty() ? type : type + " · " + String.join(", ", energies);
	}

	private static String rarityDetail(String raw) {
		return raw.equalsIgnoreCase("None") ? null : cut(blankToNull(raw), 60);
	}

	private static String rarity(String raw, Map<String, Object> mapping) {
		List<String> known = ConnectorHttp.mapValues(List.of(raw), mapping, "rarities");
		if (!known.isEmpty()) {
			return known.getFirst();
		}
		return raw.toLowerCase(Locale.ROOT).contains("rare") ? "RARE" : null;
	}

	/** «001» y «1» son el mismo número: se guarda sin ceros delante, como en el resto de cartas. */
	private static String number(String localId) {
		return localId.matches("0+\\d+") ? localId.replaceFirst("^0+(?=\\d)", "") : localId;
	}

	private static String image(String base, String quality) {
		return base == null || base.isBlank() ? null : base + "/" + quality + ".jpg";
	}

	private static Map<String, List<JsonNode>> bySet(JsonNode cards) {
		Map<String, List<JsonNode>> bySet = new HashMap<>();
		cards.forEach(c -> bySet.computeIfAbsent(setOf(text(c.path("id"))), k -> new ArrayList<>()).add(c));
		return bySet;
	}

	private static String setOf(String cardId) {
		int dash = cardId.lastIndexOf('-');
		return dash < 0 ? cardId : cardId.substring(0, dash);
	}

	private static boolean valid(String id) {
		return id != null && id.matches("[A-Za-z0-9.-]{1,30}-[A-Za-z0-9]{1,20}");
	}

	private static LocalDate date(String s) {
		try {
			return s.isBlank() ? null : LocalDate.parse(s);
		}
		catch (DateTimeParseException ex) {
			return null;
		}
	}

	private static Instant instant(String s) {
		try {
			return s.isBlank() ? null : OffsetDateTime.parse(s).toInstant();
		}
		catch (DateTimeParseException ex) {
			return null;
		}
	}

}
