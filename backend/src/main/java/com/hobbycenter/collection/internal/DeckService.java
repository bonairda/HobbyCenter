package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.content.ItemCatalog.SimilarItem;
import com.hobbycenter.content.ItemCatalog.Wanted;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Mazos de los juegos de cartas (ADR-250): qué lleva, qué se tiene, qué falta y cuánto cuesta. Las reglas de
 * cada juego solo avisan: no impiden guardar un mazo a medias. Solo los ve su dueño.
 */
@Service
@Transactional
class DeckService {

	static final int MAX_DECKS = 200;

	static final int MAX_CARDS = 300;

	/** MAIN, el mazo; EXTRA, lo que va aparte (líder, comandante, Extra Deck, digihuevos); SIDE, el banquillo. */
	enum Zone {

		MAIN, EXTRA, SIDE

	}

	/** Qué hace que dos cartas sean la misma para tenerla y para contar copias. */
	private enum Same {

		/** El nombre: cualquier edición vale. */
		NAME,
		/** El número completo: las versiones especiales llevan el mismo. */
		CODE,
		/** Dos con el mismo nombre pueden ser cartas distintas: solo la misma edición. */
		PRINT

	}

	/** @param max null = sin máximo; {@code copies}: cuántas iguales como mucho */
	private record Rules(int min, Integer max, int copies, Same same) {
	}

	private static final Rules UNKNOWN = new Rules(0, null, 99, Same.PRINT);

	private static final Map<String, Rules> RULES = Map.ofEntries(
			Map.entry("MAGIC", new Rules(60, null, 4, Same.NAME)),
			Map.entry("POKEMON", new Rules(60, 60, 4, Same.PRINT)),
			Map.entry("YUGIOH", new Rules(40, 60, 3, Same.NAME)),
			Map.entry("ONE_PIECE", new Rules(50, 50, 4, Same.CODE)),
			Map.entry("LORCANA", new Rules(60, null, 4, Same.NAME)),
			Map.entry("DIGIMON", new Rules(50, 50, 4, Same.CODE)),
			Map.entry("STAR_WARS_UNLIMITED", new Rules(50, null, 3, Same.NAME)),
			Map.entry("RIFTBOUND", new Rules(40, 40, 3, Same.NAME)),
			Map.entry("DRAGON_BALL", new Rules(50, 50, 4, Same.CODE)),
			Map.entry("FLESH_AND_BLOOD", new Rules(60, null, 3, Same.NAME)),
			Map.entry("GUNDAM", new Rules(50, 50, 4, Same.CODE)),
			Map.entry("UNION_ARENA", new Rules(50, 50, 4, Same.CODE)));

	/** Tierras y energías básicas: de esas, las que se quiera. */
	private static final Pattern UNLIMITED = Pattern.compile(
			"(snow-covered )?(plains|island|swamp|mountain|forest)|wastes|(basic )?(grass|fire|water|lightning|psychic|fighting|darkness|metal|fairy) energy",
			Pattern.CASE_INSENSITIVE);

	private final JdbcClient jdbc;

	private final HobbyRules rules;

	private final ItemCatalog items;

	private final ItemRefs refs;

	private final UserItemRepository userItems;

	private final CollectionService collection;

	private final Clock clock;

	DeckService(JdbcClient jdbc, HobbyRules rules, ItemCatalog items, ItemRefs refs, UserItemRepository userItems,
			CollectionService collection, Clock clock) {
		this.jdbc = jdbc;
		this.rules = rules;
		this.items = items;
		this.refs = refs;
		this.userItems = userItems;
		this.collection = collection;
		this.clock = clock;
	}

	/** @param section el juego; solo cuenta al crearlo */
	record DeckRequest(@Schema(requiredMode = REQUIRED) String name, String notes, String section) {
	}

	/** @param quantity cuántas lleva; 0 la quita */
	record DeckCardRequest(@Schema(requiredMode = REQUIRED) UUID itemId, @Schema(requiredMode = REQUIRED) Zone zone,
			@Schema(requiredMode = REQUIRED) int quantity) {
	}

	/** @param cards cartas que lleva, sin el banquillo; {@code missing}: las que faltan de todo el mazo */
	record DeckSummaryView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name,
			@Schema(requiredMode = REQUIRED) int cards, @Schema(requiredMode = REQUIRED) int missing,
			@Schema(requiredMode = REQUIRED) List<String> covers, @Schema(requiredMode = REQUIRED) Instant updatedAt) {
	}

	/** @param owned de esas, cuántas se tienen (en cualquier edición si en ese juego da igual) */
	record DeckCardView(@Schema(requiredMode = REQUIRED) CollectionItemRef item,
			@Schema(requiredMode = REQUIRED) Zone zone, @Schema(requiredMode = REQUIRED) int quantity,
			@Schema(requiredMode = REQUIRED) int owned) {
	}

	/**
	 * @param minCards cartas que pide el juego; {@code maxCards}: null si no hay máximo o no se conoce
	 * @param tooMany nombres de las que pasan de {@code maxCopies}
	 * @param missingCents lo que cuestan las que faltan, según el mercado; {@code unpriced}: las que no tienen precio
	 */
	record DeckView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String name, String notes,
			String section, @Schema(requiredMode = REQUIRED) List<DeckCardView> cards,
			@Schema(requiredMode = REQUIRED) int minCards, Integer maxCards,
			@Schema(requiredMode = REQUIRED) int maxCopies, @Schema(requiredMode = REQUIRED) List<String> tooMany,
			@Schema(requiredMode = REQUIRED) int missing, @Schema(requiredMode = REQUIRED) long missingCents,
			@Schema(requiredMode = REQUIRED) String currency, @Schema(requiredMode = REQUIRED) int unpriced) {
	}

	/** @param added cartas añadidas; {@code unknown}: líneas que no se han encontrado */
	record DeckImportView(@Schema(requiredMode = REQUIRED) int added, @Schema(requiredMode = REQUIRED) List<String> unknown) {
	}

	private record Deck(UUID id, UUID hobbyId, String section, String name, String notes, Instant updatedAt) {
	}

	private record Card(UUID deckId, UUID itemId, Zone zone, int quantity) {
	}

	@Transactional(readOnly = true)
	List<DeckSummaryView> list(UUID userId, String hobbySlug, String section) {
		HobbySummary hobby = hobby(hobbySlug);
		List<Deck> decks = jdbc.sql("""
				SELECT * FROM decks WHERE user_id = :u AND hobby_id = :h
				  AND (CAST(:section AS text) IS NULL OR section = :section) ORDER BY updated_at DESC
				""")
			.param("u", userId)
			.param("h", hobby.id())
			.param("section", section == null || section.isBlank() ? null : section, Types.VARCHAR)
			.query(DeckService::deck)
			.list();
		if (decks.isEmpty()) {
			return List.of();
		}
		List<Card> cards = cards(decks.stream().map(Deck::id).toList());
		Map<UUID, ItemSummary> known = items.find(cards.stream().map(Card::itemId).toList());
		Owned owned = owned(userId, hobby.id());
		return decks.stream().map(d -> {
			List<Card> mine = cards.stream().filter(c -> c.deckId().equals(d.id()) && known.containsKey(c.itemId())).toList();
			int missing = split(mine, known, owned, rulesOf(d)).entrySet()
				.stream()
				.mapToInt(e -> e.getKey().quantity() - e.getValue())
				.sum();
			return new DeckSummaryView(d.id(), d.name(),
					mine.stream().filter(c -> c.zone() != Zone.SIDE).mapToInt(Card::quantity).sum(), missing,
					mine.stream()
						.sorted(java.util.Comparator.comparing((Card c) -> c.zone() != Zone.EXTRA))
						.map(c -> refs.ref(known.get(c.itemId())).coverUrl())
						.filter(java.util.Objects::nonNull)
						.distinct()
						.limit(3)
						.toList(),
					d.updatedAt());
		}).toList();
	}

	DeckView create(UUID userId, String hobbySlug, DeckRequest r) {
		HobbySummary hobby = hobby(hobbySlug);
		cardType(hobby.id());
		String section = items.requireSection(hobby.id(), r.section());
		if (jdbc.sql("SELECT count(*) FROM decks WHERE user_id = :u").param("u", userId).query(Integer.class).single() >= MAX_DECKS) {
			throw ApiException.unprocessable("too-many-decks", "At most " + MAX_DECKS + " decks");
		}
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO decks (id, user_id, hobby_id, section, name, notes, created_at, updated_at)
				VALUES (:id, :u, :h, :section, :name, :notes, :now, :now)
				""")
			.param("id", id)
			.param("u", userId)
			.param("h", hobby.id())
			.param("section", section, Types.VARCHAR)
			.param("name", name(r.name()))
			.param("notes", notes(r.notes()), Types.VARCHAR)
			.param("now", now())
			.update();
		return get(userId, id);
	}

	DeckView update(UUID userId, UUID id, DeckRequest r) {
		own(userId, id);
		jdbc.sql("UPDATE decks SET name = :name, notes = :notes, updated_at = :now WHERE id = :id")
			.param("name", name(r.name()))
			.param("notes", notes(r.notes()), Types.VARCHAR)
			.param("now", now())
			.param("id", id)
			.update();
		return get(userId, id);
	}

	void delete(UUID userId, UUID id) {
		own(userId, id);
		jdbc.sql("DELETE FROM decks WHERE id = :id").param("id", id).update();
	}

	@Transactional(readOnly = true)
	DeckView get(UUID userId, UUID id) {
		Deck deck = own(userId, id);
		List<Card> cards = cards(List.of(id));
		Map<UUID, ItemSummary> known = items.find(cards.stream().map(Card::itemId).toList());
		cards = cards.stream().filter(c -> known.containsKey(c.itemId())).toList();
		Rules r = rulesOf(deck);
		Map<Card, Integer> owned = split(cards, known, owned(userId, deck.hobbyId()), r);
		int missing = 0;
		int unpriced = 0;
		long cents = 0;
		for (Card c : cards) {
			int lacking = c.quantity() - owned.get(c);
			missing += lacking;
			Long price = lacking == 0 ? null : items.marketCents(known.get(c.itemId())).orElse(null);
			cents += price == null ? 0 : price * lacking;
			unpriced += price == null ? lacking : 0;
		}
		Map<String, Integer> copies = new LinkedHashMap<>();
		Map<String, String> titles = new HashMap<>();
		for (Card c : cards) {
			ItemSummary item = known.get(c.itemId());
			if (!UNLIMITED.matcher(item.title()).matches()) {
				// Las copias se cuentan por nombre también donde cada edición es otra carta
				String key = key(item, r.same() == Same.PRINT ? Same.NAME : r.same());
				copies.merge(key, c.quantity(), Integer::sum);
				titles.putIfAbsent(key, ItemRefs.title(item));
			}
		}
		return new DeckView(id, deck.name(), deck.notes(), deck.section(),
				cards.stream()
					.map(c -> new DeckCardView(refs.ref(known.get(c.itemId())), c.zone(), c.quantity(), owned.get(c)))
					.toList(),
				r.min(), r.max(), r.copies(),
				copies.entrySet().stream().filter(e -> e.getValue() > r.copies()).map(e -> titles.get(e.getKey())).toList(),
				missing, cents, "EUR", unpriced);
	}

	DeckView setCard(UUID userId, UUID id, DeckCardRequest r) {
		Deck deck = lock(userId, id);
		if (r.itemId() == null || r.zone() == null || r.quantity() < 0 || r.quantity() > 99) {
			throw ApiException.badRequest("validation", "itemId, zone and quantity (0-99): required");
		}
		if (r.quantity() == 0) {
			jdbc.sql("DELETE FROM deck_cards WHERE deck_id = :d AND item_id = :i AND zone = :z")
				.param("d", id)
				.param("i", r.itemId())
				.param("z", r.zone().name())
				.update();
		}
		else {
			ItemSummary item = items.find(r.itemId()).filter(ItemSummary::published).orElseThrow(() -> ApiException.notFound("Item"));
			if (!item.contentTypeId().equals(cardType(deck.hobbyId()).id())
					|| deck.section() != null && items.inSection(List.of(item.id()), deck.section()).isEmpty()) {
				throw ApiException.unprocessable("other-game", "The card is from another game");
			}
			put(id, item.id(), r.zone(), r.quantity(), false);
			checkSize(id);
		}
		touch(id);
		return get(userId, id);
	}

	/** Añade lo que dice una lista pegada; lo que no se encuentra se devuelve tal cual. */
	DeckImportView importText(UUID userId, UUID id, String text) {
		Deck deck = lock(userId, id);
		if (text == null || text.isBlank() || text.length() > 20_000) {
			throw ApiException.badRequest("validation", "text: 1-20000 characters");
		}
		List<DeckText.Line> lines = DeckText.parse(text);
		if (lines.size() > MAX_CARDS) {
			throw ApiException.unprocessable("deck-too-big", "At most " + MAX_CARDS + " different cards");
		}
		UUID type = cardType(deck.hobbyId()).id();
		Map<DeckText.Line, UUID> found = new LinkedHashMap<>();
		Map<DeckText.Line, Wanted> byName = new LinkedHashMap<>();
		for (DeckText.Line line : lines) {
			List<UUID> exact = line.set() == null ? items.byCardNumber(type, deck.section(), line.number()) : List.of();
			if (!exact.isEmpty()) {
				found.put(line, exact.getFirst());
			}
			else if (line.quantity() > 0 && line.title() != null) {
				byName.put(line, new Wanted(line.title(), null, line.set(), line.set() == null ? null : line.number()));
			}
		}
		Map<Wanted, SimilarItem> similar = items.similarItems(type, deck.section(), new LinkedHashSet<>(byName.values()));
		byName.forEach((line, wanted) -> {
			SimilarItem s = similar.get(wanted);
			// Con otra edición vale; con otro nombre, no: mejor decir que no se ha encontrado
			if (s != null && plain(s.item().title()).startsWith(plain(line.title()))) {
				found.put(line, s.item().id());
			}
		});
		int added = 0;
		for (Map.Entry<DeckText.Line, UUID> e : found.entrySet()) {
			put(id, e.getValue(), e.getKey().zone(), e.getKey().quantity(), true);
			added += e.getKey().quantity();
		}
		checkSize(id);
		touch(id);
		return new DeckImportView(added, lines.stream().filter(l -> !found.containsKey(l)).map(DeckText.Line::raw).toList());
	}

	/** Pasa a la wishlist las cartas que faltan. @return cuántas distintas */
	int wishMissing(UUID userId, UUID id) {
		Set<UUID> lacking = get(userId, id).cards()
			.stream()
			.filter(c -> c.owned() < c.quantity())
			.map(c -> c.item().id())
			.collect(Collectors.toCollection(LinkedHashSet::new));
		int done = 0;
		for (UUID item : lacking) {
			UserItem now = userItems.find(userId, item).orElse(null);
			if (now == null || !now.isInWishlist()) {
				collection.save(userId, item, new UserItemRequest(null, true, null, null, null, null, null, null, null,
						null, null, null, null, null, null, null), false, null);
				done++;
			}
		}
		return done;
	}

	// --- Internos -----------------------------------------------------------------------

	/** Las que se tienen, una a una y juntando ediciones por nombre o por número. */
	private record Owned(Map<UUID, Integer> prints, Map<Same, Map<String, Integer>> keys) {
	}

	private Owned owned(UUID userId, UUID hobbyId) {
		Map<UUID, Integer> prints = userItems.findByUserAndHobby(userId, hobbyId)
			.stream()
			.filter(UserItem::isInCollection)
			.collect(Collectors.toMap(UserItem::getItemId, UserItem::getQuantity, Integer::sum));
		Map<Same, Map<String, Integer>> keys = new HashMap<>();
		items.find(prints.keySet()).values().forEach(i -> {
			for (Same same : List.of(Same.NAME, Same.CODE)) {
				keys.computeIfAbsent(same, k -> new HashMap<>()).merge(key(i, same), prints.get(i.id()), Integer::sum);
			}
		});
		return new Owned(prints, keys);
	}

	/** De cada carta del mazo, cuántas se tienen; una misma copia no cuenta en dos sitios. */
	private static Map<Card, Integer> split(List<Card> cards, Map<UUID, ItemSummary> known, Owned owned, Rules r) {
		Map<String, Integer> left = new HashMap<>();
		Map<Card, Integer> out = new LinkedHashMap<>();
		for (Card c : cards) {
			ItemSummary item = known.get(c.itemId());
			String key = key(item, r.same());
			int have = left.computeIfAbsent(key, k -> r.same() == Same.PRINT ? owned.prints().getOrDefault(c.itemId(), 0)
					: owned.keys().getOrDefault(r.same(), Map.of()).getOrDefault(k, 0));
			int used = Math.min(have, c.quantity());
			left.put(key, have - used);
			out.put(c, used);
		}
		return out;
	}

	private static String key(ItemSummary item, Same same) {
		Object game = item.attributes().get("game");
		String number = String.valueOf(item.attributes().getOrDefault("collectorNumber", item.id()));
		return game + "|" + switch (same) {
			case PRINT -> item.id().toString();
			case NAME -> plain(item.title());
			// «OP01-016_p1» es otra ilustración de la «OP01-016»
			case CODE -> number.replaceAll("_.*$", "").toUpperCase(Locale.ROOT);
		};
	}

	/** El nombre sin lo que va entre paréntesis (la versión) ni acentos. */
	private static String plain(String title) {
		return java.text.Normalizer.normalize(title.replaceAll("\\s*[(\\[].*$", ""), java.text.Normalizer.Form.NFD)
			.replaceAll("\\p{M}", "")
			.toLowerCase(Locale.ROOT)
			.strip();
	}

	private static Rules rulesOf(Deck deck) {
		return deck.section() == null ? UNKNOWN : RULES.getOrDefault(deck.section(), UNKNOWN);
	}

	private void put(UUID deckId, UUID itemId, Zone zone, int quantity, boolean add) {
		jdbc.sql("""
				INSERT INTO deck_cards (deck_id, item_id, zone, quantity, added_at) VALUES (:d, :i, :z, :n, :now)
				ON CONFLICT (deck_id, item_id, zone) DO UPDATE
				SET quantity = least(99, CASE WHEN :add THEN deck_cards.quantity ELSE 0 END + excluded.quantity)
				""")
			.param("d", deckId)
			.param("i", itemId)
			.param("z", zone.name())
			.param("n", quantity)
			.param("add", add)
			.param("now", now())
			.update();
	}

	private void checkSize(UUID deckId) {
		if (jdbc.sql("SELECT count(*) FROM deck_cards WHERE deck_id = :d").param("d", deckId).query(Integer.class).single() > MAX_CARDS) {
			throw ApiException.unprocessable("deck-too-big", "At most " + MAX_CARDS + " different cards");
		}
	}

	private void touch(UUID deckId) {
		jdbc.sql("UPDATE decks SET updated_at = :now WHERE id = :id").param("now", now()).param("id", deckId).update();
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}

	private List<Card> cards(Collection<UUID> decks) {
		return new ArrayList<>(jdbc.sql("SELECT * FROM deck_cards WHERE deck_id IN (:ids) ORDER BY added_at, item_id")
			.param("ids", decks)
			.query((rs, n) -> new Card(rs.getObject("deck_id", UUID.class), rs.getObject("item_id", UUID.class),
					Zone.valueOf(rs.getString("zone")), rs.getInt("quantity")))
			.list());
	}

	private Deck own(UUID userId, UUID id) {
		return one(userId, id, "");
	}

	private Deck lock(UUID userId, UUID id) {
		return one(userId, id, " FOR UPDATE");
	}

	private Deck one(UUID userId, UUID id, String suffix) {
		return jdbc.sql("SELECT * FROM decks WHERE id = :id AND user_id = :u" + suffix)
			.param("id", id)
			.param("u", userId)
			.query(DeckService::deck)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Deck"));
	}

	private static Deck deck(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		return new Deck(rs.getObject("id", UUID.class), rs.getObject("hobby_id", UUID.class), rs.getString("section"),
				rs.getString("name"), rs.getString("notes"), rs.getTimestamp("updated_at").toInstant());
	}

	private HobbySummary hobby(String slug) {
		return rules.activeHobby(slug).orElseThrow(() -> ApiException.notFound("Hobby"));
	}

	private ContentTypeSummary cardType(UUID hobbyId) {
		return rules.cardType(hobbyId)
			.orElseThrow(() -> ApiException.unprocessable("not-a-card-game", "Only card games have decks"));
	}

	private static String name(String value) {
		String name = value == null ? "" : value.strip();
		if (name.isEmpty() || name.length() > 100) {
			throw ApiException.badRequest("validation", "name: 1-100 characters");
		}
		return name;
	}

	private static String notes(String value) {
		if (value != null && value.length() > 2000) {
			throw ApiException.badRequest("validation", "notes: up to 2000 characters");
		}
		return value == null || value.isBlank() ? null : value.strip();
	}

}
