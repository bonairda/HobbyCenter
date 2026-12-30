package com.hobbycenter.collection.internal;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionEvents.SetCompleted;
import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;
import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.CatalogSet;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.content.ItemCatalog.SetMember;
import com.hobbycenter.content.SetEdits;
import com.hobbycenter.content.SetEdits.SetScope;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.admin.AdminActionRecorded;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;

/**
 * Coleccionar sets (ADR-116). Un set es una serie del catálogo (ADR-101), un set de cartas (las del
 * mismo valor en el atributo de set) o una lista marcada como set. Lo que se tiene sale siempre de
 * la colección: marcar una carta la añade y desmarcarla la quita.
 */
@Service
@Transactional
public class SetService {

	static final int MAX_FOLLOWS = 200;

	static final int MAX_MARKS = 500;

	static final int MAX_MEMBERS = 3000;

	enum Kind {

		SERIES, CARD, LIST

	}

	/** La clave de un set: {@code series:<item>}, {@code list:<lista>} o {@code card:<tipo>:<valor en base64url>}. */
	record SetKey(Kind kind, UUID id, String value) {

		static SetKey series(UUID itemId) {
			return new SetKey(Kind.SERIES, itemId, null);
		}

		static SetKey list(UUID listId) {
			return new SetKey(Kind.LIST, listId, null);
		}

		static SetKey card(UUID contentTypeId, String value) {
			return new SetKey(Kind.CARD, contentTypeId, value);
		}

		static SetKey parse(String raw) {
			if (raw == null) {
				throw ApiException.notFound("Set");
			}
			String[] parts = raw.split(":", 3);
			try {
				return switch (parts[0]) {
					case "series" -> parts.length == 2 ? series(UUID.fromString(parts[1])) : invalid();
					case "list" -> parts.length == 2 ? list(UUID.fromString(parts[1])) : invalid();
					case "card" -> parts.length == 3 ? card(UUID.fromString(parts[1]),
							new String(Base64.getUrlDecoder().decode(parts[2]), StandardCharsets.UTF_8)) : invalid();
					default -> invalid();
				};
			}
			catch (IllegalArgumentException ex) {
				throw ApiException.notFound("Set");
			}
		}

		private static SetKey invalid() {
			throw ApiException.notFound("Set");
		}

		String format() {
			return switch (kind) {
				case SERIES -> "series:" + id;
				case LIST -> "list:" + id;
				case CARD -> "card:" + id + ":"
						+ Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
			};
		}

		/** Los sets del catálogo cuentan para los logros; los propios no (se pueden hacer a medida). */
		boolean official() {
			return kind != Kind.LIST;
		}

	}

	/** Un item del set: su número y rareza si los tiene. */
	record Member(UUID itemId, String number, String rarity) {
	}

	/**
	 * Lo que es un set, sin el progreso de nadie.
	 * @param ownerId dueño (solo sets propios)
	 * @param contentTypeId tipo de las cartas (sets de cartas), para las etiquetas de rareza y grupo
	 * @param size cuántos items tiene
	 * @param members sus items en orden; null en los listados («Explorar»), que solo necesitan el total
	 */
	record SetInfo(SetKey key, UUID hobbyId, String name, String description, String group, UUID coverItemId,
			LocalDate releasedOn, UUID ownerId, boolean publicSet, UUID contentTypeId, int size, List<Member> members) {

		SetInfo(SetKey key, UUID hobbyId, String name, String description, String group, UUID coverItemId,
				LocalDate releasedOn, UUID ownerId, boolean publicSet, UUID contentTypeId, List<Member> members) {
			this(key, hobbyId, name, description, group, coverItemId, releasedOn, ownerId, publicSet, contentTypeId,
					members.size(), members);
		}

		int total() {
			return size;
		}

	}

	/** Cómo sigue alguien un set. */
	record Follow(String key, UUID hobbyId, boolean goal, LocalDate goalDue, boolean alertOnSale, Instant completedAt) {
	}

	/** Lo que tiene una persona: copias de cada item en la colección y lo que está en su wishlist. */
	record Mine(Map<UUID, Integer> quantities, Set<UUID> wished) {

		static final Mine NONE = new Mine(Map.of(), Set.of());

		int owned(SetInfo set) {
			return (int) set.members().stream().filter(m -> quantities.containsKey(m.itemId())).count();
		}

		int duplicates(SetInfo set) {
			return set.members().stream().mapToInt(m -> Math.max(0, quantities.getOrDefault(m.itemId(), 0) - 1)).sum();
		}

		int owned(Collection<UUID> itemIds) {
			return (int) itemIds.stream().filter(quantities::containsKey).count();
		}

		int duplicates(Collection<UUID> itemIds) {
			return itemIds.stream().mapToInt(id -> Math.max(0, quantities.getOrDefault(id, 0) - 1)).sum();
		}

	}

	/** @param plain una lista normal, sin convertir en lista para completar (ADR-177) */
	record Progress(SetInfo set, Integer owned, Integer duplicates, Follow follow, String ownerUsername, boolean mine,
			boolean plain) {

		Progress(SetInfo set, Integer owned, Integer duplicates, Follow follow, String ownerUsername, boolean mine) {
			this(set, owned, duplicates, follow, ownerUsername, mine, false);
		}

	}

	record Explore(List<Progress> page, int pageNumber, int size, long total, List<Group> groups) {
	}

	/** Un grupo de sets (p. ej. el juego) con su etiqueta. */
	record Group(String code, String label) {
	}

	record Rarity(String code, String label, int total, int owned) {
	}

	/** @param added lo que ha añadido el equipo a mano (ADR-379) */
	record Detail(Progress progress, Map<UUID, ItemSummary> items, Mine mine, List<Rarity> rarities,
			Map<String, String> rarityLabels, Set<UUID> added) {
	}

	private final JdbcClient jdbc;

	private final ItemCatalog catalog;

	private final HobbyCatalog hobbies;

	private final ItemRefs refs;

	private final HobbyRules rules;

	private final CollectionService collection;

	private final UserItemRepository userItems;

	private final UserDirectory users;

	private final ListSharing sharing;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final SetEdits edits;

	SetService(JdbcClient jdbc, ItemCatalog catalog, HobbyCatalog hobbies, ItemRefs refs, HobbyRules rules,
			CollectionService collection, UserItemRepository userItems, UserDirectory users,
			ApplicationEventPublisher events, Clock clock, ListSharing sharing,
			SetEdits edits) {
		this.edits = edits;
		this.sharing = sharing;
		this.jdbc = jdbc;
		this.catalog = catalog;
		this.hobbies = hobbies;
		this.refs = refs;
		this.rules = rules;
		this.collection = collection;
		this.userItems = userItems;
		this.users = users;
		this.events = events;
		this.clock = clock;
	}

	// --- Qué es un set ------------------------------------------------------------------------

	/** El set con sus items, si existe y quien mira puede verlo. */
	@Transactional(readOnly = true)
	Optional<SetInfo> info(SetKey key, UUID viewer) {
		return switch (key.kind()) {
			case SERIES -> series(key.id());
			case CARD -> catalog.catalogSet(key.id(), key.value())
				.map(s -> cardInfo(s, catalog.catalogSetMembers(s.contentTypeId(), s.value())));
			case LIST -> listSet(key.id(), viewer);
		};
	}

	/** La portada la eligió la administración, en vez de salir por precio (ADR-173). */
	@Transactional(readOnly = true)
	boolean coverChosen(SetInfo set) {
		return set.key().kind() == Kind.CARD && set.coverItemId() != null
				&& catalog.catalogSetCoverChosen(set.key().id(), set.key().value(), set.coverItemId());
	}

	SetInfo require(SetKey key, UUID viewer) {
		SetInfo info = info(key, viewer).orElseThrow(() -> ApiException.notFound("Set"));
		if (rules.activeHobby(info.hobbyId()).isEmpty()) {
			throw ApiException.notFound("Set");
		}
		return info;
	}

	private Optional<SetInfo> series(UUID seriesId) {
		ItemSummary series = refs.summaries(List.of(seriesId)).get(seriesId);
		if (series == null || !series.published()) {
			return Optional.empty();
		}
		List<UUID> ids = catalog.seriesMembers(List.of(seriesId)).getOrDefault(seriesId, List.of());
		if (ids.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new SetInfo(SetKey.series(seriesId), series.hobbyId(), ItemRefs.title(series), null, null,
				seriesId, series.releaseDate(), null, true, null,
				ids.stream().limit(MAX_MEMBERS).map(id -> new Member(id, null, null)).toList()));
	}

	private SetInfo cardInfo(CatalogSet s, List<SetMember> members) {
		return new SetInfo(SetKey.card(s.contentTypeId(), s.value()), s.hobbyId(), s.name(), null, s.group(),
				s.coverItemId(), s.releasedOn(), null, true, s.contentTypeId(),
				members.stream().limit(MAX_MEMBERS).map(m -> new Member(m.itemId(), m.number(), m.rarity())).toList());
	}

	/** Una lista marcada como set: pública (y su dueño deja ver sus listas), de quien mira o compartida con él (ADR-141). */
	private Optional<SetInfo> listSet(UUID listId, UUID viewer) {
		record Row(UUID userId, UUID hobbyId, String name, String description, boolean isPublic) {
		}
		Optional<Row> row = jdbc.sql("""
				SELECT user_id, hobby_id, name, description, visibility = 'PUBLIC' FROM user_lists
				WHERE id = :id AND is_set AND hobby_id IS NOT NULL AND deleted_at IS NULL
				""")
			.param("id", listId)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
					rs.getString(4), rs.getBoolean(5)))
			.optional();
		if (row.isEmpty()) {
			return Optional.empty();
		}
		Row r = row.get();
		boolean own = r.userId().equals(viewer);
		if (!own) {
			Optional<PublicUser> owner = users.byId(r.userId());
			boolean shared = owner.isPresent() && sharing.access(listId, r.userId(), viewer).isPresent();
			if (!shared && (!r.isPublic() || owner.isEmpty() || !users.canSee(owner.get(), viewer, owner.get().showLists()))) {
				return Optional.empty();
			}
		}
		List<UUID> ids = jdbc.sql("SELECT item_id FROM user_list_items WHERE list_id = :l ORDER BY position, added_at")
			.param("l", listId)
			.query(UUID.class)
			.list();
		Map<UUID, ItemSummary> items = refs.summaries(ids);
		List<Member> members = ids.stream()
			.filter(id -> items.get(id) != null && items.get(id).published())
			.limit(MAX_MEMBERS)
			.map(id -> new Member(id, null, null))
			.toList();
		return Optional.of(new SetInfo(SetKey.list(listId), r.hobbyId(), r.name(), r.description(), null,
				members.isEmpty() ? null : members.get(0).itemId(), null, r.userId(), r.isPublic(), null, members));
	}

	// --- Lo de cada persona --------------------------------------------------------------------

	Mine mine(UUID userId, String hobbySlug) {
		if (userId == null) {
			return Mine.NONE;
		}
		HobbyRules.Visibility vis = rules.visibility();
		Map<UUID, Integer> quantities = new HashMap<>();
		Set<UUID> wished = new HashSet<>();
		for (UserItem u : collection.rows(userId, hobbySlug, null)) {
			if (vis.inCollection(u)) {
				quantities.put(u.getItemId(), Math.max(1, u.getQuantity()));
			}
			if (vis.inWishlist(u)) {
				wished.add(u.getItemId());
			}
		}
		return new Mine(quantities, wished);
	}

	private Map<String, Follow> follows(UUID userId, UUID hobbyId) {
		if (userId == null) {
			return Map.of();
		}
		return jdbc.sql("""
				SELECT set_key, hobby_id, goal, goal_due, alert_on_sale, completed_at FROM set_follows
				WHERE user_id = :u AND (CAST(:h AS uuid) IS NULL OR hobby_id = :h)
				""")
			.param("u", userId)
			.param("h", hobbyId)
			.query((rs, n) -> new Follow(rs.getString(1), rs.getObject(2, UUID.class), rs.getBoolean(3),
					rs.getObject(4, LocalDate.class), rs.getBoolean(5),
					rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant()))
			.list()
			.stream()
			.collect(Collectors.toMap(Follow::key, f -> f, (a, b) -> a, LinkedHashMap::new));
	}

	/** Las expansiones de cartas de un hobby por su clave, sin sus cartas (el total ya viene contado). */
	private Map<String, SetInfo> cardSets(UUID hobbyId) {
		Map<String, SetInfo> out = new LinkedHashMap<>();
		for (CatalogSet s : catalog.catalogSets(hobbyId)) {
			SetKey key = SetKey.card(s.contentTypeId(), s.value());
			out.put(key.format(), new SetInfo(key, s.hobbyId(), s.name(), null, s.group(), s.coverItemId(),
					s.releasedOn(), null, true, s.contentTypeId(), s.size(), null));
		}
		return out;
	}

	/** Cuántas cartas distintas tengo de cada expansión, y cuántas copias de más. */
	private record CardCounts(Map<String, Integer> owned, Map<String, Integer> duplicates) {

		Progress progress(SetInfo set, Map<String, Follow> follows) {
			String key = set.key().format();
			return new Progress(set, owned.getOrDefault(key, 0), duplicates.getOrDefault(key, 0), follows.get(key), null,
					false);
		}

	}

	/** Sin pedir las cartas de cada expansión: por la de cada carta mía. */
	private CardCounts cardCounts(Mine mine) {
		CardCounts out = new CardCounts(new HashMap<>(), new HashMap<>());
		catalog.catalogSetsOf(mine.quantities().keySet()).forEach((itemId, refs) -> refs.forEach(ref -> {
			String key = SetKey.card(ref.contentTypeId(), ref.value()).format();
			out.owned().merge(key, 1, Integer::sum);
			out.duplicates().merge(key, Math.max(0, mine.quantities().get(itemId) - 1), Integer::sum);
		}));
		return out;
	}

	private Progress progress(SetInfo set, UUID viewer, Mine mine, Map<String, Follow> follows) {
		String owner = set.ownerId() == null ? null
				: users.byId(set.ownerId()).map(PublicUser::username).orElse(null);
		return new Progress(set, viewer == null ? null : mine.owned(set), viewer == null ? null : mine.duplicates(set),
				follows.get(set.key().format()), owner, set.ownerId() != null && set.ownerId().equals(viewer));
	}

	/**
	 * «Mis sets»: los que sigo, mis sets propios y los que he empezado (tengo algo). Primero los
	 * objetivos (por fecha), luego los más cerca de completarse; los completos, al final.
	 */
	@Transactional(readOnly = true)
	List<Progress> mySets(UUID userId, String hobbySlug, String section) {
		HobbySummary hobby = rules.activeHobby(hobbySlug).orElseThrow(() -> ApiException.notFound("Hobby"));
		Mine mine = mine(userId, hobbySlug);
		Map<String, Follow> follows = follows(userId, hobby.id());
		Set<String> keys = new LinkedHashSet<>(follows.keySet());
		jdbc.sql("SELECT id FROM user_lists WHERE user_id = :u AND hobby_id = :h AND is_set AND deleted_at IS NULL")
			.param("u", userId)
			.param("h", hobby.id())
			.query(UUID.class)
			.list()
			.forEach(id -> keys.add(SetKey.list(id).format()));
		Set<UUID> owned = mine.quantities().keySet();
		catalog.seriesOf(owned).values().forEach(s -> s.forEach(id -> keys.add(SetKey.series(id).format())));
		CardCounts cards = cardCounts(mine);
		keys.addAll(cards.owned().keySet());
		Map<String, SetInfo> known = cardSets(hobby.id());
		List<Progress> out = new ArrayList<>();
		for (String raw : keys) {
			// Las expansiones, de una vez: con una colección grande son cientos (ADR-305)
			SetInfo card = known.get(raw);
			if (card != null) {
				if (inSection(card, section, userId)) {
					out.add(cards.progress(card, follows));
				}
				continue;
			}
			SetKey key;
			try {
				key = SetKey.parse(raw);
			}
			catch (ApiException ex) {
				continue;
			}
			// Las mías salen también vacías: si no, una lista recién creada no se encuentra (ADR-177)
			info(key, userId).filter(s -> s.hobbyId().equals(hobby.id()))
				.filter(s -> s.total() == 0 ? userId.equals(s.ownerId()) : inSection(s, section, userId))
				.ifPresent(s -> out.add(progress(s, userId, mine, follows)));
		}
		out.sort(MY_ORDER);
		return out;
	}

	/**
	 * Mis listas normales que tocan este hobby (ADR-177): las suyas y las que no son de ninguno pero
	 * tienen algo de él. Solo cuenta lo de este hobby (y de esa sección); la última tocada, primero.
	 */
	@Transactional(readOnly = true)
	List<Progress> myPlainLists(UUID userId, String hobbySlug, String section) {
		HobbySummary hobby = rules.activeHobby(hobbySlug).orElseThrow(() -> ApiException.notFound("Hobby"));
		record Row(UUID id, UUID hobbyId, String name, String description, boolean isPublic) {
		}
		List<Row> rows = jdbc.sql("""
				SELECT id, hobby_id, name, description, visibility = 'PUBLIC' FROM user_lists
				WHERE user_id = :u AND NOT is_set AND deleted_at IS NULL AND (hobby_id IS NULL OR hobby_id = :h)
				ORDER BY updated_at DESC
				""")
			.param("u", userId)
			.param("h", hobby.id())
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
					rs.getString(4), rs.getBoolean(5)))
			.list();
		if (rows.isEmpty()) {
			return List.of();
		}
		Map<UUID, List<UUID>> itemsByList = new HashMap<>();
		jdbc.sql("SELECT list_id, item_id FROM user_list_items WHERE list_id IN (:ids) ORDER BY position, added_at")
			.param("ids", rows.stream().map(Row::id).toList())
			.query((rs, n) -> itemsByList.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
				.add(rs.getObject(2, UUID.class)))
			.list();
		Map<UUID, ItemSummary> items = refs
			.summaries(itemsByList.values().stream().flatMap(List::stream).distinct().toList());
		Set<UUID> here = items.values()
			.stream()
			.filter(i -> i.published() && i.hobbyId().equals(hobby.id()))
			.map(ItemSummary::id)
			.collect(Collectors.toSet());
		if (section != null && !section.isBlank()) {
			here = catalog.inSection(here, section);
		}
		Mine mine = mine(userId, hobbySlug);
		List<Progress> out = new ArrayList<>();
		for (Row r : rows) {
			List<UUID> all = itemsByList.getOrDefault(r.id(), List.of());
			List<Member> members = all.stream().filter(here::contains).map(id -> new Member(id, null, null)).toList();
			// Vacía, solo si es de este hobby; con cosas, solo si alguna es de aquí
			if (members.isEmpty() && (r.hobbyId() == null || !all.isEmpty())) {
				continue;
			}
			SetInfo info = new SetInfo(SetKey.list(r.id()), hobby.id(), r.name(), r.description(), null,
					members.isEmpty() ? null : members.get(0).itemId(), null, userId, r.isPublic(), null, members);
			out.add(new Progress(info, mine.owned(info), mine.duplicates(info), null, null, true, true));
		}
		return out;
	}

	/** Un set de cartas lleva su sección; los demás (propios, series) son de ella si tienen algo suyo. */
	private boolean inSection(SetInfo set, String section, UUID viewer) {
		if (section == null || section.isBlank()) {
			return true;
		}
		if (set.group() != null) {
			return set.group().equals(section);
		}
		// Un set propio aún sin sus cartas (Explorar no las pide hasta ahora)
		SetInfo full = set.members() != null ? set : info(set.key(), viewer).orElse(null);
		return full != null && full.members() != null
				&& !catalog.inSection(full.members().stream().map(Member::itemId).toList(), section).isEmpty();
	}

	private static final Comparator<Progress> MY_ORDER = Comparator
		.comparing((Progress p) -> p.owned() != null && p.owned() == p.set().total())
		.thenComparing(p -> !(p.follow() != null && p.follow().goal()))
		.thenComparing(p -> p.follow() == null ? null : p.follow().goalDue(), Comparator.nullsLast(Comparator.naturalOrder()))
		.thenComparing(p -> -(double) Objects.requireNonNullElse(p.owned(), 0) / Math.max(1, p.set().total()))
		.thenComparing(p -> p.set().name(), String.CASE_INSENSITIVE_ORDER);

	/**
	 * «Explorar»: todos los sets del hobby (de cartas, series y sets propios públicos), los más nuevos
	 * primero. {@code q} busca en el nombre (sin acentos ni mayúsculas); {@code group} filtra.
	 */
	@Transactional(readOnly = true)
	Explore explore(String hobbySlug, String q, String group, int page, int size, UUID viewer) {
		HobbySummary hobby = rules.activeHobby(hobbySlug).orElseThrow(() -> ApiException.notFound("Hobby"));
		List<SetInfo> all = new ArrayList<>();
		all.addAll(cardSets(hobby.id()).values());
		List<UUID> seriesIds = catalog.seriesIn(hobby.id());
		Map<UUID, List<UUID>> seriesMembers = catalog.seriesMembers(seriesIds);
		Map<UUID, ItemSummary> seriesItems = refs.summaries(seriesIds);
		for (UUID id : seriesIds) {
			ItemSummary item = seriesItems.get(id);
			List<UUID> members = seriesMembers.getOrDefault(id, List.of());
			if (item != null && item.published() && !members.isEmpty()) {
				all.add(new SetInfo(SetKey.series(id), hobby.id(), ItemRefs.title(item), null, null, id,
						item.releaseDate(), null, true, null, members.stream().map(m -> new Member(m, null, null)).toList()));
			}
		}
		all.addAll(publicListSets(hobby.id(), viewer));

		Map<String, String> groupLabels = groupLabels(hobby.id());
		String needle = fold(q);
		List<SetInfo> filtered = all.stream()
			.filter(s -> needle.isEmpty() || fold(s.name()).contains(needle))
			.filter(s -> inSection(s, group, viewer))
			.sorted(Comparator.comparing(SetInfo::releasedOn, Comparator.nullsLast(Comparator.reverseOrder()))
				.thenComparing(SetInfo::name, String.CASE_INSENSITIVE_ORDER))
			.toList();
		int p = Math.max(0, page);
		int sz = Math.max(1, Math.min(size, 60));
		List<SetInfo> slice = filtered.stream().skip((long) p * sz).limit(sz).toList();
		Mine mine = viewer == null ? Mine.NONE : mine(viewer, hobbySlug);
		Map<String, Follow> follows = follows(viewer, hobby.id());
		CardCounts cards = cardCounts(mine);
		List<Progress> out = slice.stream().map(s -> {
			if (s.key().kind() == Kind.CARD) {
				return viewer == null ? new Progress(s, null, null, null, null, false) : cards.progress(s, follows);
			}
			// Sets propios de la página: sus items para saber cuántos tiene quien mira
			SetInfo full = s.members() != null ? s : info(s.key(), viewer).orElse(null);
			if (full == null) {
				return new Progress(s, viewer == null ? null : 0, viewer == null ? null : 0, follows.get(s.key().format()),
						null, false);
			}
			return progress(full, viewer, mine, follows);
		}).toList();
		List<Group> groups = all.stream()
			.map(SetInfo::group)
			.filter(Objects::nonNull)
			.distinct()
			.map(g -> new Group(g, groupLabels.getOrDefault(g, g)))
			.sorted(Comparator.comparing(Group::label, String.CASE_INSENSITIVE_ORDER))
			.toList();
		return new Explore(out, p, sz, filtered.size(), groups);
	}

	private List<SetInfo> publicListSets(UUID hobbyId, UUID viewer) {
		record Row(UUID id, UUID userId, String name, String description, LocalDate updated, int size, UUID first) {
		}
		List<Row> rows = jdbc.sql("""
				SELECT l.id, l.user_id, l.name, l.description, l.updated_at::date,
				       count(li.item_id) AS size, (array_agg(li.item_id ORDER BY li.position))[1] AS first
				FROM user_lists l JOIN user_list_items li ON li.list_id = l.id
				WHERE l.hobby_id = :h AND l.is_set AND l.visibility = 'PUBLIC' AND l.deleted_at IS NULL
				GROUP BY l.id
				""")
			.param("h", hobbyId)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
					rs.getString(4), rs.getObject(5, LocalDate.class), rs.getInt(6), rs.getObject(7, UUID.class)))
			.list();
		Map<UUID, Boolean> visibleOwner = new HashMap<>();
		List<SetInfo> out = new ArrayList<>();
		for (Row r : rows) {
			boolean ok = visibleOwner.computeIfAbsent(r.userId(), u -> u.equals(viewer) || users.byId(u)
				.map(owner -> users.canSee(owner, viewer, owner.showLists()))
				.orElse(false));
			if (ok) {
				out.add(new SetInfo(SetKey.list(r.id()), hobbyId, r.name(), r.description(), null, r.first(), null,
						r.userId(), true, null, r.size(), null));
			}
		}
		return out;
	}

	/** Un set con sus items y lo que tiene quien mira (si hay sesión). */
	@Transactional(readOnly = true)
	Detail detail(String rawKey, UUID viewer) {
		SetInfo set = require(SetKey.parse(rawKey), viewer);
		String slug = rules.activeHobby(set.hobbyId()).map(HobbySummary::slug).orElseThrow();
		Mine mine = viewer == null ? Mine.NONE : mine(viewer, slug);
		Map<String, Follow> follows = follows(viewer, set.hobbyId());
		Map<UUID, ItemSummary> items = refs.summaries(set.members().stream().map(Member::itemId).toList());
		Map<String, String> rarityLabels = set.contentTypeId() == null ? Map.of()
				: optionLabels(set.contentTypeId(), "rarity");
		Map<String, int[]> counts = new LinkedHashMap<>();
		rarityLabels.keySet().forEach(code -> counts.put(code, new int[2]));
		for (Member m : set.members()) {
			if (m.rarity() != null) {
				int[] c = counts.computeIfAbsent(m.rarity(), k -> new int[2]);
				c[0]++;
				if (mine.quantities().containsKey(m.itemId())) {
					c[1]++;
				}
			}
		}
		List<Rarity> rarities = counts.entrySet()
			.stream()
			.filter(e -> e.getValue()[0] > 0)
			.map(e -> new Rarity(e.getKey(), rarityLabels.getOrDefault(e.getKey(), e.getKey()), e.getValue()[0],
					e.getValue()[1]))
			.toList();
		return new Detail(progress(set, viewer, mine, follows), items, mine, rarities, rarityLabels,
				set.key().official() ? edits.added(scope(set.key())) : Set.of());
	}

	/** Etiqueta del grupo de un set de cartas (p. ej. el nombre del juego). */
	String groupLabel(SetInfo set) {
		if (set.group() == null || set.contentTypeId() == null) {
			return null;
		}
		return optionLabels(set.contentTypeId(), "group").getOrDefault(set.group(), set.group());
	}

	private Map<String, String> groupLabels(UUID hobbyId) {
		Map<String, String> out = new HashMap<>();
		hobbies.publicContentTypes()
			.stream()
			.filter(t -> t.hobbyId().equals(hobbyId) && t.setGrouping() != null)
			.forEach(t -> out.putAll(optionLabels(t.id(), "group")));
		return out;
	}

	/** Etiquetas de las opciones del atributo que hace de rareza o de grupo en un tipo con sets. */
	private Map<String, String> optionLabels(UUID contentTypeId, String role) {
		return hobbies.contentType(contentTypeId).filter(t -> t.setGrouping() != null).flatMap(t -> {
			String attr = "rarity".equals(role) ? t.setGrouping().rarity() : t.setGrouping().group();
			if (attr == null) {
				return Optional.empty();
			}
			return hobbies.publishedSchema(contentTypeId)
				.flatMap(s -> s.attributes().stream().filter(a -> a.key().equals(attr)).findFirst());
		})
			.map(def -> def.options() == null ? Map.<String, String>of()
					: def.options()
						.stream()
						.collect(Collectors.toMap(AttributeDef.Option::value, o -> I18n.resolve(o.label()),
								(a, b) -> a, LinkedHashMap::new)))
			.orElse(Map.of());
	}

	// --- Cambiar una lista del catálogo (ADR-379) ----------------------------------------------

	private static SetScope scope(SetKey key) {
		return key.kind() == Kind.CARD ? SetScope.card(key.id(), key.value()) : SetScope.series(key.id());
	}

	/** Una expansión o una serie; las listas de la gente las cambia su dueño. */
	private SetInfo requireOfficial(String rawKey) {
		SetInfo set = require(SetKey.parse(rawKey), null);
		if (!set.key().official()) {
			throw ApiException.notFound("Set");
		}
		return set;
	}

	/** El equipo añade items a una expansión o a una serie, o los quita. */
	void editItems(UUID adminId, String rawKey, Collection<UUID> itemIds, boolean included) {
		SetInfo set = requireOfficial(rawKey);
		int changed = edits.edit(scope(set.key()), itemIds, included, adminId);
		if (changed > 0) {
			events.publishEvent(new AdminActionRecorded(adminId, included ? "admin.set.items-added" : "admin.set.items-removed",
					"SET", set.key().id(), Map.of("set", set.name(), "count", changed)));
		}
	}

	/** Lo que se ha quitado a mano, para poder devolverlo. */
	@Transactional(readOnly = true)
	List<ItemSummary> removedItems(String rawKey) {
		List<UUID> ids = edits.removed(scope(requireOfficial(rawKey).key()));
		Map<UUID, ItemSummary> items = refs.summaries(ids);
		return ids.stream().map(items::get).filter(Objects::nonNull).toList();
	}

	// --- Seguir, marcar y completar ------------------------------------------------------------

	/** Sigue un set (o cambia cómo): objetivo, fecha y aviso cuando se venda lo que falta. */
	Progress follow(UUID userId, String rawKey, boolean goal, LocalDate goalDue, boolean alertOnSale) {
		SetKey key = SetKey.parse(rawKey);
		SetInfo set = require(key, userId);
		// La clave del enlace puede ser de antes (ADR-185): se guarda siempre la de ahora
		key = set.key();
		if (goalDue != null && goalDue.isBefore(LocalDate.now(clock))) {
			throw ApiException.badRequest("validation", "goalDue: not in the past");
		}
		long count = jdbc.sql("SELECT count(*) FROM set_follows WHERE user_id = :u AND set_key <> :k")
			.param("u", userId)
			.param("k", key.format())
			.query(Long.class)
			.single();
		if (count >= MAX_FOLLOWS) {
			throw ApiException.unprocessable("too-many-sets", "You can follow up to " + MAX_FOLLOWS + " sets");
		}
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.sql("""
				INSERT INTO set_follows (user_id, set_key, hobby_id, goal, goal_due, alert_on_sale, created_at, updated_at)
				VALUES (:u, :k, :h, :goal, :due, :alert, :now, :now)
				ON CONFLICT (user_id, set_key) DO UPDATE SET goal = EXCLUDED.goal, goal_due = EXCLUDED.goal_due,
				  alert_on_sale = EXCLUDED.alert_on_sale, updated_at = EXCLUDED.updated_at
				""")
			.param("u", userId)
			.param("k", key.format())
			.param("h", set.hobbyId())
			.param("goal", goal)
			.param("due", goal ? goalDue : null)
			.param("alert", alertOnSale)
			.param("now", now)
			.update();
		String slug = rules.activeHobby(set.hobbyId()).map(HobbySummary::slug).orElseThrow();
		Mine mine = mine(userId, slug);
		// Seguir un set que ya está completo lo deja anotado sin avisar (no es una novedad)
		if (mine.owned(set) == set.total()) {
			markCompleted(userId, key, now);
		}
		return progress(set, userId, mine, follows(userId, set.hobbyId()));
	}

	void unfollow(UUID userId, String rawKey) {
		SetKey key = SetKey.parse(rawKey);
		jdbc.sql("DELETE FROM set_follows WHERE user_id = :u AND set_key IN (:k)")
			.param("u", userId)
			.param("k", List.of(key.format(), info(key, userId).map(SetInfo::key).orElse(key).format()))
			.update();
	}

	/** Un set propio se sigue solo: su dueño ve su progreso y se le avisa al completarlo. */
	void ownListBecameSet(UUID userId, UUID listId, UUID hobbyId, boolean isSet) {
		String key = SetKey.list(listId).format();
		if (!isSet) {
			jdbc.sql("DELETE FROM set_follows WHERE user_id = :u AND set_key = :k").param("u", userId).param("k", key).update();
			return;
		}
		Timestamp now = Timestamp.from(clock.instant());
		jdbc.sql("""
				INSERT INTO set_follows (user_id, set_key, hobby_id, created_at, updated_at)
				VALUES (:u, :k, :h, :now, :now)
				ON CONFLICT (user_id, set_key) DO UPDATE SET hobby_id = EXCLUDED.hobby_id
				""")
			.param("u", userId)
			.param("k", key)
			.param("h", hobbyId)
			.param("now", now)
			.update();
	}

	/**
	 * Marca o desmarca items del set: los añade a la colección o los quita de ella (al añadirlos
	 * salen de la wishlist, ADR-155). Solo items del set; como mucho {@value #MAX_MARKS} a la vez.
	 */
	Progress mark(UUID userId, String rawKey, Collection<UUID> itemIds, boolean owned) {
		if (itemIds == null || itemIds.isEmpty()) {
			throw ApiException.badRequest("validation", "itemIds: required");
		}
		if (itemIds.size() > MAX_MARKS) {
			throw ApiException.badRequest("validation", "itemIds: up to " + MAX_MARKS);
		}
		SetInfo set = require(SetKey.parse(rawKey), userId);
		Set<UUID> members = set.members().stream().map(Member::itemId).collect(Collectors.toSet());
		if (!members.containsAll(itemIds)) {
			throw ApiException.badRequest("validation", "itemIds: only items of this set");
		}
		String slug = rules.activeHobby(set.hobbyId()).map(HobbySummary::slug).orElseThrow();
		Mine before = mine(userId, slug);
		for (UUID id : new LinkedHashSet<>(itemIds)) {
			boolean has = before.quantities().containsKey(id);
			if (has == owned) {
				continue;
			}
			collection.save(userId, id, new UserItemRequest(owned, null, null, null, null, null, null, null, null, null,
					null, null, null, null, null, null), false, null);
		}
		Mine after = mine(userId, slug);
		return progress(set, userId, after, follows(userId, set.hobbyId()));
	}

	/** Pone en la wishlist lo que falta del set (lo que ya está, en la colección o en la wishlist, no). */
	int wishlistMissing(UUID userId, String rawKey) {
		SetInfo set = require(SetKey.parse(rawKey), userId);
		HobbyRules.Visibility vis = rules.visibility();
		Set<UUID> already = new HashSet<>();
		userItems.findByUser(userId)
			.stream()
			.filter(u -> vis.inCollection(u) || vis.inWishlist(u))
			.forEach(u -> already.add(u.getItemId()));
		int added = 0;
		for (Member m : set.members()) {
			if (already.contains(m.itemId())) {
				continue;
			}
			collection.save(userId, m.itemId(), new UserItemRequest(null, true, null, null, null, null, null, null, null,
					null, null, null, null, null, null, null), false, null);
			added++;
		}
		return added;
	}

	/**
	 * Tras añadir un item a la colección: los sets que sigue la persona y lo contienen, si ahora están
	 * completos, se anotan como completados (una sola vez) y se avisa.
	 */
	void itemAdded(UUID userId, UUID itemId) {
		Set<String> keys = keysOf(itemId);
		if (keys.isEmpty()) {
			return;
		}
		List<String> pending = jdbc.sql("""
				SELECT set_key FROM set_follows WHERE user_id = :u AND completed_at IS NULL AND set_key IN (:k)
				""")
			.param("u", userId)
			.param("k", keys)
			.query(String.class)
			.list();
		for (String raw : pending) {
			SetKey key = SetKey.parse(raw);
			Optional<SetInfo> set = info(key, userId);
			if (set.isEmpty() || set.get().total() == 0) {
				continue;
			}
			Optional<HobbySummary> hobby = rules.activeHobby(set.get().hobbyId());
			if (hobby.isEmpty()) {
				continue;
			}
			Mine mine = mine(userId, hobby.get().slug());
			if (mine.owned(set.get()) == set.get().total() && markCompleted(userId, key, Timestamp.from(clock.instant()))) {
				events.publishEvent(new SetCompleted(userId, raw, set.get().name(), hobby.get().id(), hobby.get().slug(),
						set.get().total(), key.official()));
			}
		}
	}

	/** Anota el set como completado si no lo estaba; {@code true} si lo ha anotado ahora. */
	private boolean markCompleted(UUID userId, SetKey key, Timestamp now) {
		return jdbc.sql("""
				UPDATE set_follows SET completed_at = :now, updated_at = :now
				WHERE user_id = :u AND set_key = :k AND completed_at IS NULL
				""")
			.param("now", now)
			.param("u", userId)
			.param("k", key.format())
			.update() == 1;
	}

	/** Claves de los sets que contienen un item: su set de cartas, sus series y los sets propios. */
	@Transactional(readOnly = true)
	public Set<String> keysOf(UUID itemId) {
		Set<String> keys = new LinkedHashSet<>();
		catalog.catalogSetsOf(List.of(itemId))
			.getOrDefault(itemId, List.of())
			.forEach(s -> keys.add(SetKey.card(s.contentTypeId(), s.value()).format()));
		catalog.seriesOf(List.of(itemId))
			.getOrDefault(itemId, Set.of())
			.forEach(s -> keys.add(SetKey.series(s).format()));
		jdbc.sql("""
				SELECT l.id FROM user_lists l JOIN user_list_items li ON li.list_id = l.id
				WHERE li.item_id = :i AND l.is_set AND l.deleted_at IS NULL
				""")
			.param("i", itemId)
			.query(UUID.class)
			.list()
			.forEach(id -> keys.add(SetKey.list(id).format()));
		return keys;
	}

	/** Nombre de un set para un aviso (sin comprobar quién lo ve: el aviso es para quien lo sigue). */
	@Transactional(readOnly = true)
	public Optional<String> name(String rawKey, UUID follower) {
		try {
			return info(SetKey.parse(rawKey), follower).map(SetInfo::name);
		}
		catch (ApiException ex) {
			return Optional.empty();
		}
	}

	/** Sets del catálogo completados (los logros no cuentan los propios). */
	@Transactional(readOnly = true)
	public long completedOfficial(UUID userId, UUID hobbyId) {
		return jdbc.sql("""
				SELECT count(*) FROM set_follows
				WHERE user_id = :u AND completed_at IS NOT NULL AND set_key NOT LIKE 'list:%'
				  AND (CAST(:h AS uuid) IS NULL OR hobby_id = :h)
				""")
			.param("u", userId)
			.param("h", hobbyId)
			.query(Long.class)
			.single();
	}

	/** Al fusionar items: lo que se seguía de la serie que desaparece pasa a la que queda. */
	void itemMerged(UUID sourceId, UUID targetId) {
		String from = SetKey.series(sourceId).format();
		String to = SetKey.series(targetId).format();
		jdbc.sql("""
				DELETE FROM set_follows f WHERE f.set_key = :from
				  AND EXISTS (SELECT 1 FROM set_follows o WHERE o.user_id = f.user_id AND o.set_key = :to)
				""")
			.param("from", from)
			.param("to", to)
			.update();
		jdbc.sql("UPDATE set_follows SET set_key = :to WHERE set_key = :from").param("from", from).param("to", to).update();
	}

	static String fold(String s) {
		if (s == null) {
			return "";
		}
		return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
	}

}
