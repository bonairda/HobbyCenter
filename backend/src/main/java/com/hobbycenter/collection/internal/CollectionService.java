package com.hobbycenter.collection.internal;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.TrackingStates;
import com.hobbycenter.collection.CollectionEvents.ItemAddedToCollection;
import com.hobbycenter.collection.CollectionEvents.ItemAddedToWishlist;
import com.hobbycenter.collection.CollectionEvents.TrackingStatusChanged;
import com.hobbycenter.collection.internal.CollectionDtos.CollectionStatsView;
import com.hobbycenter.collection.internal.CollectionDtos.FollowedHobbyView;
import com.hobbycenter.collection.internal.CollectionDtos.MoneyTotal;
import com.hobbycenter.collection.internal.CollectionDtos.ProgressUnitView;
import com.hobbycenter.collection.internal.CollectionDtos.PublicUserItemView;
import com.hobbycenter.collection.internal.CollectionDtos.TrackingStateView;
import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;
import com.hobbycenter.collection.internal.CollectionDtos.UserItemView;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.configuration.HobbyCatalog.ProgressUnit;
import com.hobbycenter.collection.RecordPreferences;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.EditionSummary;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

/**
 * Relación del usuario con los items (colección, wishlist, seguimiento) y hobbies que
 * sigue. Los listados se filtran y paginan en memoria sobre las relaciones del usuario
 * (como mucho {@code collection.max_items}), porque los títulos viven en Content.
 */
@Service
@Transactional
class CollectionService {

	static final String MAX_ITEMS = "collection.max_items";

	private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

	private final UserItemRepository userItems;

	private final ItemRefs refs;

	private final ItemCatalog itemCatalog;

	private final HobbyRules rules;

	private final EntitlementService entitlements;

	private final UserDirectory users;

	private final ApplicationEventPublisher events;

	private final JdbcClient jdbc;

	private final Clock clock;

	private final RecordPreferences preferences;

	private final com.hobbycenter.configuration.HobbyCatalog hobbies;

	CollectionService(UserItemRepository userItems, ItemRefs refs, ItemCatalog itemCatalog, HobbyRules rules,
			EntitlementService entitlements, UserDirectory users, ApplicationEventPublisher events, JdbcClient jdbc,
			Clock clock, RecordPreferences preferences, com.hobbycenter.configuration.HobbyCatalog hobbies) {
		this.hobbies = hobbies;
		this.preferences = preferences;
		this.userItems = userItems;
		this.refs = refs;
		this.itemCatalog = itemCatalog;
		this.rules = rules;
		this.entitlements = entitlements;
		this.users = users;
		this.events = events;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	// --- Hobbies que sigo ---------------------------------------------------------

	@Transactional(readOnly = true)
	List<FollowedHobbyView> followedHobbies(UUID userId) {
		Map<UUID, java.time.Instant> followed = new LinkedHashMap<>();
		jdbc.sql("SELECT hobby_id, followed_at FROM user_hobbies WHERE user_id = :u ORDER BY sort_order, followed_at")
			.param("u", userId)
			.query((rs, n) -> followed.put(rs.getObject("hobby_id", UUID.class),
					rs.getTimestamp("followed_at").toInstant()))
			.list();
		List<FollowedHobbyView> result = new ArrayList<>();
		followed.forEach((hobbyId, at) -> rules.activeHobby(hobbyId)
			.ifPresent(h -> result.add(new FollowedHobbyView(h.slug(), I18n.resolve(h.name()), h.icon(), h.color(), at))));
		return result;
	}

	void follow(UUID userId, String slug) {
		HobbySummary hobby = rules.activeHobby(slug).orElseThrow(() -> ApiException.notFound("Hobby"));
		follow(userId, hobby.id());
	}

	private void follow(UUID userId, UUID hobbyId) {
		jdbc.sql("INSERT INTO user_hobbies (user_id, hobby_id) VALUES (:u, :h) ON CONFLICT DO NOTHING")
			.param("u", userId)
			.param("h", hobbyId)
			.update();
	}

	void unfollow(UUID userId, String slug) {
		HobbySummary hobby = rules.activeHobby(slug).orElseThrow(() -> ApiException.notFound("Hobby"));
		jdbc.sql("DELETE FROM user_hobbies WHERE user_id = :u AND hobby_id = :h")
			.param("u", userId)
			.param("h", hobby.id())
			.update();
	}

	@Transactional(readOnly = true)
	List<TrackingStateView> trackingStates(String slug, String type) {
		HobbySummary hobby = rules.activeHobby(slug).orElseThrow(() -> ApiException.notFound("Hobby"));
		return rules.trackingStates(hobby, type == null || type.isBlank() ? null : type)
			.stream()
			.map(s -> new TrackingStateView(s.code(), I18n.resolve(s.label())))
			.toList();
	}

	// --- Mis items ------------------------------------------------------------------

	@Transactional(readOnly = true)
	UserItemView myItem(UUID userId, UUID itemId) {
		ItemSummary item = itemCatalog.find(itemId).orElseThrow(() -> ApiException.notFound("Item"));
		return userItems.find(userId, itemId).map(u -> view(u, item, editionLabel(u))).orElseGet(() -> emptyView(item));
	}

	/**
	 * Crea o actualiza la relación. {@code replace}: PUT (todo el estado) o PATCH
	 * (solo los campos presentes). Si queda vacía (ni colección, ni wishlist, ni
	 * seguimiento) se borra.
	 */
	UserItemView save(UUID userId, UUID itemId, UserItemRequest r, boolean replace, Integer expectedVersion) {
		return save(userId, itemId, r, replace, expectedVersion, false);
	}

	/**
	 * Lo que cambia la persona en el momento: al darlo por terminado se apunta que fue hoy y, si deja de
	 * estarlo, se quita la fecha (ADR-190). En lo que viene de otra app no: ahí la fecha no se sabe.
	 */
	UserItemView saveByHand(UUID userId, UUID itemId, UserItemRequest r, boolean replace, Integer expectedVersion) {
		return save(userId, itemId, r, replace, expectedVersion, true);
	}

	private UserItemView save(UUID userId, UUID itemId, UserItemRequest r, boolean replace, Integer expectedVersion,
			boolean byHand) {
		ItemSummary item = itemCatalog.find(itemId).orElseThrow(() -> ApiException.notFound("Item"));
		if (!item.published()) {
			throw ApiException.unprocessable("item-not-published", "Only published items can be added");
		}
		ContentTypeSummary type = rules.contentType(item.contentTypeId())
			.filter(ContentTypeSummary::isPublic)
			.orElseThrow(() -> ApiException.notFound("Item"));
		HobbySummary hobby = rules.activeHobby(type.hobbyId()).orElseThrow(() -> ApiException.notFound("Item"));

		Optional<UserItem> existing = userItems.find(userId, itemId);
		if (expectedVersion != null && existing.isPresent() && existing.get().getVersion() != expectedVersion) {
			throw ApiException.conflict("version-conflict", "The resource was modified by someone else");
		}
		UserItem.State before = existing.map(UserItem::state).orElse(null);
		UserItem.State merged = granted(userId, before, merge(before, r, replace));
		if (byHand) {
			merged = bought(before, dated(before, merged));
		}
		Map<String, Integer> languages = r.languages() != null ? CardLanguages.validate(r.languages())
				: byHand && !replace ? usual(userId, item, existing.orElse(null), merged) : null;
		if (languages != null && CardLanguages.copies(languages) > merged.quantity()) {
			merged = UserItem.withQuantity(merged, CardLanguages.copies(languages));
		}
		UserItem.State next = UserItem.withProgress(merged, ProgressRules.normalize(
				ProgressRules.keepAchievements(merged.progress(), before == null ? null : before.progress()),
				hobby.progressUnits(type.code()), item.attributes(), "COMPLETED".equals(merged.trackingStatus())
						&& (before == null || !"COMPLETED".equals(before.trackingStatus()))));
		validate(next, before, hobby, type, userId);
		checkReleased(item, next, before);

		UserItem userItem = existing.orElseGet(() -> new UserItem(userId, itemId, item.hobbyId(), item.contentTypeId()));
		userItem.apply(next, clock.instant());
		if (Boolean.TRUE.equals(r.clearEdition()) || (replace && r.editionId() == null)) {
			userItem.setEditionId(null);
		}
		if (r.editionId() != null) {
			EditionSummary edition = itemCatalog.editionsById(List.of(r.editionId())).get(r.editionId());
			if (edition == null || !edition.itemId().equals(itemId)) {
				throw ApiException.badRequest("validation", "editionId: not an edition of this item");
			}
			userItem.setEditionId(edition.id());
		}
		if (r.forTrade() != null) {
			userItem.setForTrade(r.forTrade());
		}
		if (!userItem.isInCollection()) {
			userItem.setForTrade(false);
			userItem.setForSale(false);
		}
		if (r.location() != null) {
			userItem.setLocation(place(r.location()));
		}
		if (!userItem.isInCollection()) {
			userItem.setLocation(null);
		}
		userItem.setLanguages(!hasLanguages(userItem) ? Map.of()
				: CardLanguages.fit(languages != null ? languages : userItem.getLanguages(), userItem.getQuantity()));
		if (userItem.isEmpty()) {
			existing.ifPresent(u -> u.markDeleted(clock.instant()));
			return emptyView(item);
		}
		userItems.saveAndFlush(userItem);
		follow(userId, item.hobbyId());
		publishEvents(userId, item, hobby, before, next);
		return view(userItem, item, editionLabel(userItem));
	}

	/** Un sitio de la casa: una línea de hasta 60 letras; vacío, ninguno (ADR-249). */
	static String place(String value) {
		String clean = value == null ? "" : value.strip().replaceAll("\\s+", " ");
		check(clean.length() <= 60, "location: up to 60 characters");
		return clean.isEmpty() ? null : clean;
	}

	/** Cambia el nombre de un sitio en todo lo que se guarda en él; vacío, lo quita. */
	int renameLocation(UUID userId, String from, String to) {
		String place = place(to);
		int moved = jdbc.sql("""
				UPDATE user_items SET location = :to, version = version + 1, updated_at = :now
				WHERE user_id = :u AND location = :from AND deleted_at IS NULL
				""")
			.param("to", place, java.sql.Types.VARCHAR)
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.param("u", userId)
			.param("from", from)
			.update();
		return moved + jdbc.sql("UPDATE item_copies SET location = :to WHERE user_id = :u AND location = :from")
			.param("to", place, java.sql.Types.VARCHAR)
			.param("u", userId)
			.param("from", from)
			.update();
	}

	private UserItem.State dated(UserItem.State before, UserItem.State next) {
		boolean was = before != null && TrackingStates.done(before.trackingStatus());
		boolean is = TrackingStates.done(next.trackingStatus());
		if (is && !was && next.finishedAt() == null) {
			java.time.LocalDate today = java.time.LocalDate.now(clock);
			return UserItem.withFinish(next, next.startedAt() != null && next.startedAt().isAfter(today) ? next.startedAt()
					: today);
		}
		return was && !is && Objects.equals(before.finishedAt(), next.finishedAt()) ? UserItem.withFinish(next, null)
				: next;
	}

	/** Lo que entra en la colección, o al que se le pone precio, sin decir qué día se compró: hoy (ADR-197). */
	private UserItem.State bought(UserItem.State before, UserItem.State next) {
		boolean arrives = next.inCollection() && (before == null || !before.inCollection());
		boolean priced = next.purchasePriceCents() != null && (before == null || before.purchasePriceCents() == null);
		return next.inCollection() && next.acquiredAt() == null && (arrives || priced)
				? UserItem.withPurchaseDay(next, java.time.LocalDate.now(clock)) : next;
	}

	/** Las copias de más van en el idioma que la persona tiene elegido para sus cartas (ADR-206). */
	private Map<String, Integer> usual(UUID userId, ItemSummary item, UserItem now, UserItem.State next) {
		int more = !next.inCollection() ? 0
				: next.quantity() - (now != null && now.isInCollection() ? now.getQuantity() : 0);
		if (more <= 0 || !isCard(item.contentTypeId())) {
			return null;
		}
		String language = preferences.of(userId).cardLanguage();
		if (language == null) {
			return null;
		}
		Map<String, Integer> out = new java.util.TreeMap<>(now == null ? Map.of() : now.getLanguages());
		out.merge(language, more, Integer::sum);
		return out;
	}

	private static final String COMPLETED = "COMPLETED";

	/** Solo las cartas que se tienen llevan idioma: los tipos con expansiones (ADR-116). */
	boolean hasLanguages(UserItem u) {
		return u.isInCollection() && isCard(u.getContentTypeId());
	}

	private boolean isCard(UUID contentTypeId) {
		return rules.contentType(contentTypeId).map(t -> t.setGrouping() != null).orElse(false);
	}

	/**
	 * Apunta por dónde va (ADR-121). Empieza el seguimiento si no lo había y, al llegar al final, lo da
	 * por terminado; volver atrás desde «terminado» lo deja otra vez en curso.
	 */
	UserItemView saveProgress(UUID userId, UUID itemId, String unitKey, int value) {
		ItemSummary item = itemCatalog.find(itemId).orElseThrow(() -> ApiException.notFound("Item"));
		ContentTypeSummary type = rules.contentType(item.contentTypeId()).orElseThrow(() -> ApiException.notFound("Item"));
		HobbySummary hobby = rules.activeHobby(type.hobbyId()).orElseThrow(() -> ApiException.notFound("Item"));
		List<ProgressUnit> units = hobby.progressUnits(type.code());
		ProgressUnit unit = units.stream()
			.filter(u -> u.key().equals(unitKey))
			.findFirst()
			.orElseThrow(() -> ApiException.badRequest("validation", "unit: not a progress unit of this item"));
		check(value >= 0 && value <= ProgressRules.MAX, "value: 0-" + ProgressRules.MAX);
		UserItemView now = myItem(userId, itemId);
		Map<String, Object> progress = new HashMap<>(now.progress());
		progress.put(unit.key(), value);
		List<String> states = rules.trackingStates(hobby).stream().map(HobbyRules.TrackingState::code).toList();
		boolean finished = unit == units.getFirst() && unit.finished(item.attributes(), value) && states.contains("COMPLETED");
		String status = now.trackingStatus();
		if (finished) {
			status = "COMPLETED";
		}
		else if (value > 0 || status == null || "COMPLETED".equals(status)) {
			// Un tomo no reabre algo terminado: solo la unidad principal
			if (!"COMPLETED".equals(status) || unit == units.getFirst()) {
				status = CollectionImportService.adaptStatus("IN_PROGRESS", states);
			}
		}
		java.time.LocalDate today = java.time.LocalDate.now(clock);
		java.time.LocalDate started = now.startedAt() == null && value > 0 ? today : now.startedAt();
		java.time.LocalDate ended = !TrackingStates.done(status) ? null : now.finishedAt() != null ? now.finishedAt() : today;
		if (started != null && ended != null && ended.isBefore(started)) {
			ended = started;
		}
		return save(userId, itemId, new UserItemRequest(now.inCollection(), now.inWishlist(), now.wishlistPriority(), status,
				progress, now.quantity(), now.condition() == null ? null : UserItem.Condition.valueOf(now.condition()),
				now.acquiredAt(), now.purchasePriceCents(), now.currency(), now.personalRating(), now.notes(),
				now.customAttributes(), now.visibility() == null ? null : UserItem.Visibility.valueOf(now.visibility()),
				started, ended, now.editionId(), null, now.forTrade()), true, null);
	}

	private List<ProgressUnitView> units(ItemSummary item) {
		if (item == null) {
			return List.of();
		}
		return ProgressRules.of(units(item.hobbyId(), item.contentTypeId()), item.attributes())
			.stream()
			.map(u -> new ProgressUnitView(u.key(), I18n.resolve(u.label()), I18n.resolve(u.plural()),
					u.totalOf(item.attributes()), u.parts()))
			.toList();
	}

	private List<ProgressUnit> units(UUID hobbyId, UUID contentTypeId) {
		return rules.activeHobby(hobbyId)
			.flatMap(h -> rules.contentType(contentTypeId).map(t -> h.progressUnits(t.code())))
			.orElse(List.of());
	}

	private String editionLabel(UserItem u) {
		return u.getEditionId() == null ? null
				: itemCatalog.editionsById(List.of(u.getEditionId()))
					.values()
					.stream()
					.map(EditionSummary::label)
					.findFirst()
					.orElse(null);
	}

	void remove(UUID userId, UUID itemId) {
		userItems.find(userId, itemId).ifPresent(u -> u.markDeleted(clock.instant()));
	}

	/** Filtros de {@code GET /me/items}. {@code sort}: updated, title, priority, rating, quantity, price, added, sale. */
	/**
	 * @param section sección del hobby (p. ej. un juego de cartas, ADR-124); null = todas
	 * @param forSale solo lo que se lleva a vender, o solo lo que no (ADR-232)
	 */
	record MyItemsQuery(String hobby, String section, Boolean inCollection, Boolean inWishlist, String status, String q,
			Integer minQuantity, Integer maxQuantity, String language, Boolean forSale, String location, String sort, int page,
			int size) {
	}

	/**
	 * Algo al azar de lo pendiente o en pausa que ya se pueda empezar (ADR-336).
	 * @param not lo último propuesto: no se repite mientras haya otra cosa
	 */
	@Transactional(readOnly = true)
	Optional<UserItemView> nextUp(UUID userId, String hobby, String section, UUID not) {
		HobbyRules.Visibility vis = rules.visibility();
		List<UserItem> waiting = new ArrayList<>(rowsFor(userId, hobby, section).stream().filter(u -> {
			String state = vis.trackingStatus(u);
			return TrackingStates.PLANNED.equals(TrackingStates.common(state)) || TrackingStates.ON_HOLD.equals(state);
		}).toList());
		Map<UUID, ItemSummary> items = refs.summaries(waiting.stream().map(UserItem::getItemId).toList());
		waiting.removeIf(u -> !items.containsKey(u.getItemId()) || items.get(u.getItemId()).upcoming(clock));
		if (waiting.size() > 1) {
			waiting.removeIf(u -> u.getItemId().equals(not));
		}
		if (waiting.isEmpty()) {
			return Optional.empty();
		}
		UserItem chosen = waiting.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(waiting.size()));
		return Optional.of(view(chosen, items.get(chosen.getItemId()), editionLabel(chosen)));
	}

	@Transactional(readOnly = true)
	PageResponse<UserItemView> myItems(UUID userId, MyItemsQuery query) {
		List<UserItem> rows = rowsFor(userId, query.hobby(), query.section());
		HobbyRules.Visibility vis = rules.visibility();
		Predicate<UserItem> filter = u -> (query.minQuantity() == null || u.getQuantity() >= query.minQuantity())
				&& (query.maxQuantity() == null || u.getQuantity() <= query.maxQuantity())
				&& (query.forSale() == null || u.isForSale() == query.forSale())
				&& (query.location() == null || query.location().isBlank() || (query.location().equals(CardLanguages.NONE)
						? u.isInCollection() && u.getLocation() == null : query.location().equals(u.getLocation())))
				&& (query.language() == null || query.language().isBlank() || inLanguage(u, query.language()))
				&& (query.inCollection() == null || vis.inCollection(u) == query.inCollection())
				&& (query.inWishlist() == null || vis.inWishlist(u) == query.inWishlist())
				&& (query.status() == null || query.status().isBlank()
						|| (query.status().equals("ANY") ? vis.trackingStatus(u) != null
								: query.status().equals(vis.trackingStatus(u))));
		rows = rows.stream().filter(filter).toList();
		Map<UUID, ItemSummary> items = refs.summaries(rows.stream().map(UserItem::getItemId).toList());
		Set<UUID> matching = itemCatalog.matchingTitle(items.keySet(), query.q());
		List<UserItem> visible = new ArrayList<>(rows.stream()
			.filter(u -> items.containsKey(u.getItemId()) && matching.contains(u.getItemId()))
			.toList());
		visible.sort(comparator(query.sort(), items));
		// Nombres de las ediciones de toda la página en una sola consulta
		Map<UUID, String> editionLabels = new HashMap<>();
		itemCatalog.editionsById(visible.stream().map(UserItem::getEditionId).filter(Objects::nonNull).toList())
			.values()
			.forEach(e -> editionLabels.put(e.id(), e.label()));
		return page(visible, query.page(), query.size(),
				u -> view(u, items.get(u.getItemId()), editionLabels.get(u.getEditionId())));
	}

	private boolean inLanguage(UserItem u, String language) {
		return language.equals(CardLanguages.NONE)
				? hasLanguages(u) && CardLanguages.copies(u.getLanguages()) < u.getQuantity()
				: u.getLanguages().containsKey(language);
	}

	/** true → ids en colección; false → ids en wishlist (máx. 5000 de cada). */
	@Transactional(readOnly = true)
	java.util.Map<Boolean, List<UUID>> myItemIds(UUID userId) {
		List<UUID> owned = jdbc.sql("SELECT item_id FROM user_items WHERE user_id = :u AND deleted_at IS NULL AND in_collection LIMIT 5000")
			.param("u", userId)
			.query(UUID.class)
			.list();
		List<UUID> wished = jdbc.sql("SELECT item_id FROM user_items WHERE user_id = :u AND deleted_at IS NULL AND in_wishlist LIMIT 5000")
			.param("u", userId)
			.query(UUID.class)
			.list();
		return java.util.Map.of(true, owned, false, wished);
	}

	/** Copias de lo que tengo repetido; de lo demás, una. */
	@Transactional(readOnly = true)
	Map<UUID, Integer> myQuantities(UUID userId) {
		Map<UUID, Integer> out = new java.util.HashMap<>();
		jdbc.sql("""
				SELECT item_id, quantity FROM user_items
				WHERE user_id = :u AND deleted_at IS NULL AND in_collection AND quantity > 1 LIMIT 5000
				""")
			.param("u", userId)
			.query((rs, n) -> out.put(rs.getObject("item_id", UUID.class), rs.getInt("quantity")))
			.list();
		return out;
	}

	/** Estado de seguimiento de cada item que sigo (para los botones rápidos de las tarjetas). */
	@Transactional(readOnly = true)
	Map<UUID, String> myTracking(UUID userId) {
		Map<UUID, String> out = new java.util.HashMap<>();
		jdbc.sql("""
				SELECT item_id, tracking_status FROM user_items
				WHERE user_id = :u AND deleted_at IS NULL AND tracking_status IS NOT NULL
				ORDER BY updated_at DESC LIMIT 5000
				""")
			.param("u", userId)
			.query((rs, n) -> out.put(rs.getObject("item_id", UUID.class), rs.getString("tracking_status")))
			.list();
		return out;
	}

	@Transactional(readOnly = true)
	List<CollectionDtos.HobbyCountView> countByHobby(UUID userId) {
		Map<UUID, String> hobbyOf = hobbies.contentTypes()
			.stream()
			.collect(java.util.stream.Collectors.toMap(t -> t.id(), t -> t.hobbySlug()));
		Map<String, Long> counts = new java.util.TreeMap<>();
		jdbc.sql("""
				SELECT content_type_id, count(*) FROM user_items
				WHERE user_id = :u AND deleted_at IS NULL AND in_collection GROUP BY content_type_id
				""").param("u", userId).query(rs -> {
			String hobby = hobbyOf.get(rs.getObject(1, UUID.class));
			if (hobby != null) {
				counts.merge(hobby, rs.getLong(2), Long::sum);
			}
		});
		return counts.entrySet().stream().map(e -> new CollectionDtos.HobbyCountView(e.getKey(), e.getValue())).toList();
	}

	@Transactional(readOnly = true)
	CollectionStatsView stats(UUID userId, String hobby, String section) {
		List<UserItem> rows = rowsFor(userId, hobby, section);
		long collection = 0;
		long quantity = 0;
		long wishlist = 0;
		long tracked = 0;
		Map<String, Long> values = new TreeMap<>();
		Map<String, Long> byStatus = new TreeMap<>();
		Map<String, Long> byLanguage = new TreeMap<>();
		Map<String, Long> byLocation = new TreeMap<>();
		HobbyRules.Visibility vis = rules.visibility();
		for (UserItem u : rows) {
			if (vis.inCollection(u)) {
				collection++;
				quantity += u.getQuantity();
				u.getLanguages().keySet().forEach(l -> byLanguage.merge(l, 1L, Long::sum));
				if (u.getLocation() != null) {
					byLocation.merge(u.getLocation(), 1L, Long::sum);
				}
				if (inLanguage(u, CardLanguages.NONE)) {
					byLanguage.merge(CardLanguages.NONE, 1L, Long::sum);
				}
				if (u.getPurchasePriceCents() != null) {
					values.merge(u.getCurrency() == null ? "EUR" : u.getCurrency(),
							u.getPurchasePriceCents() * u.getQuantity(), Long::sum);
				}
			}
			if (vis.inWishlist(u)) {
				wishlist++;
			}
			if (vis.trackingStatus(u) != null) {
				tracked++;
				byStatus.merge(vis.trackingStatus(u), 1L, Long::sum);
			}
		}
		List<MoneyTotal> totals = values.entrySet().stream().map(e -> new MoneyTotal(e.getKey(), e.getValue())).toList();
		return new CollectionStatsView(collection, quantity, wishlist, tracked, totals, byStatus, byLanguage, byLocation);
	}

	// --- Público ----------------------------------------------------------------------

	enum Shelf {

		COLLECTION, WISHLIST

	}

	@Transactional(readOnly = true)
	PageResponse<PublicUserItemView> publicShelf(String username, Optional<UUID> viewer, Shelf shelf, String hobby,
			int page, int size) {
		PublicUser user = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		boolean shown = shelf == Shelf.COLLECTION ? user.showCollection() : user.showWishlist();
		if (!users.canSee(user, viewer.orElse(null), shown)) {
			throw ApiException.forbidden("private-content", "This section is private");
		}
		boolean own = viewer.map(user.id()::equals).orElse(false);
		HobbyRules.Visibility vis = rules.visibility();
		List<UserItem> rows = rowsFor(user.id(), hobby).stream()
			.filter(u -> shelf == Shelf.COLLECTION ? vis.inCollection(u) : vis.inWishlist(u))
			.filter(u -> own || u.getVisibility() != UserItem.Visibility.PRIVATE)
			.toList();
		Map<UUID, ItemSummary> items = refs.summaries(rows.stream().map(UserItem::getItemId).toList());
		List<UserItem> visible = new ArrayList<>(rows.stream()
			.filter(u -> items.containsKey(u.getItemId()) && items.get(u.getItemId()).published())
			.toList());
		visible.sort(comparator(shelf == Shelf.WISHLIST ? "priority" : "added", items));
		return page(visible, page, size,
				u -> new PublicUserItemView(refs.ref(items.get(u.getItemId())), u.getQuantity(),
						u.getCondition() == null ? null : u.getCondition().name(), toInt(u.getPersonalRating()),
						toInt(u.getWishlistPriority()), vis.trackingStatus(u)));
	}

	// --- Export CSV -----------------------------------------------------------------

	@Transactional(readOnly = true)
	String exportCsv(UUID userId, String hobby, String section) {
		List<UserItem> rows = rowsFor(userId, hobby, section);
		Map<UUID, ItemSummary> items = refs.summaries(rows.stream().map(UserItem::getItemId).toList());
		StringBuilder csv = new StringBuilder("﻿");
		// item_id primero: el mismo fichero se puede volver a importar (ADR-096)
		csv.append(String.join(",", "item_id", "title", "hobby", "type", "in_collection", "in_wishlist", "wishlist_priority",
				"tracking_status", "quantity", "condition", "acquired_at", "purchase_price", "currency",
				"personal_rating", "started_at", "finished_at", "notes", "progress", "languages", "location"))
			.append("\r\n");
		for (UserItem u : rows) {
			ItemSummary item = items.get(u.getItemId());
			if (item == null) {
				continue;
			}
			var ref = refs.ref(item);
			List<Object> cells = new ArrayList<>(List.of(item.id(), ItemRefs.title(item), ref.hobby(), ref.contentType(),
					u.isInCollection(), u.isInWishlist()));
			cells.add(u.getWishlistPriority());
			cells.add(u.getTrackingStatus());
			cells.add(u.getQuantity());
			cells.add(u.getCondition());
			cells.add(u.getAcquiredAt());
			cells.add(u.getPurchasePriceCents() == null ? null
					: java.math.BigDecimal.valueOf(u.getPurchasePriceCents(), 2).toPlainString());
			cells.add(u.getCurrency());
			cells.add(u.getPersonalRating());
			cells.add(u.getStartedAt());
			cells.add(u.getFinishedAt());
			cells.add(u.getNotes());
			cells.add(units(item.hobbyId(), item.contentTypeId()).stream()
				.findFirst()
				.map(unit -> u.getProgress().get(unit.key()))
				.orElse(null));
			cells.add(CardLanguages.format(u.getLanguages()));
			cells.add(u.getLocation());
			csv.append(String.join(",", cells.stream().map(CollectionService::csvCell).toList())).append("\r\n");
		}
		return csv.toString();
	}

	/** Comillas si hace falta y sin fórmulas (inyección CSV: =, +, -, @ al inicio). */
	static String csvCell(Object value) {
		if (value == null) {
			return "";
		}
		String s = value.toString();
		if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0 && !(value instanceof Number)) {
			s = "'" + s;
		}
		if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
			s = "\"" + s.replace("\"", "\"\"") + "\"";
		}
		return s;
	}

	// --- Internos -------------------------------------------------------------------

	/** Filas de la persona (de un hobby o de todos), para el valor de la colección. */
	@Transactional(readOnly = true)
	List<UserItem> rows(UUID userId, String hobby, String section) {
		return rowsFor(userId, hobby, section);
	}

	private List<UserItem> rowsFor(UUID userId, String hobby, String section) {
		List<UserItem> rows = rowsFor(userId, hobby);
		if (section == null || section.isBlank()) {
			return rows;
		}
		Set<UUID> in = itemCatalog.inSection(rows.stream().map(UserItem::getItemId).toList(), section);
		return rows.stream().filter(u -> in.contains(u.getItemId())).toList();
	}

	private List<UserItem> rowsFor(UUID userId, String hobby) {
		if (hobby == null || hobby.isBlank()) {
			return userItems.findByUser(userId);
		}
		return rules.activeHobby(hobby)
			.map(h -> userItems.findByUserAndHobby(userId, h.id()))
			.orElseThrow(() -> ApiException.notFound("Hobby"));
	}

	private static UserItem.State merge(UserItem.State before, UserItemRequest r, boolean replace) {
		UserItem.State base = before == null || replace
				? new UserItem.State(false, false, null, null, Map.of(), 1, null, null, null, null, null, null,
						Map.of(), null, null, null)
				: before;
		String status = r.trackingStatus() == null ? base.trackingStatus()
				: r.trackingStatus().isBlank() ? null : r.trackingStatus().trim();
		return new UserItem.State(pick(r.inCollection(), base.inCollection()), pick(r.inWishlist(), base.inWishlist()),
				r.wishlistPriority() == null ? base.wishlistPriority() : Short.valueOf(r.wishlistPriority().shortValue()), status,
				pick(r.progress(), base.progress()), pick(r.quantity(), base.quantity()),
				pick(r.condition(), base.condition()), pick(r.acquiredAt(), base.acquiredAt()),
				pick(r.purchasePriceCents(), base.purchasePriceCents()),
				r.currency() == null ? base.currency() : r.currency().trim().toUpperCase(Locale.ROOT),
				r.personalRating() == null ? base.personalRating() : Short.valueOf(r.personalRating().shortValue()),
				r.notes() == null ? base.notes() : r.notes().isBlank() ? null : r.notes().trim(),
				pick(r.customAttributes(), base.customAttributes()), pick(r.visibility(), base.visibility()),
				pick(r.startedAt(), base.startedAt()), pick(r.finishedAt(), base.finishedAt()));
	}

	/**
	 * Lo que se deseaba y entra en la colección deja de desearse (ADR-155), venga de donde venga. Con
	 * el item ya en la colección se puede volver a desear: otra copia u otra edición. Quien quiera que se
	 * quede lo dice en Ajustes (ADR-328).
	 */
	private UserItem.State granted(UUID userId, UserItem.State before, UserItem.State next) {
		boolean arrives = next.inCollection() && before != null && !before.inCollection() && before.inWishlist();
		return arrives && !preferences.of(userId).keepWished() ? UserItem.withoutWish(next) : next;
	}

	private static <T> T pick(T value, T fallback) {
		return value != null ? value : fallback;
	}

	/** Reglas de la relación según los módulos del hobby y el tipo de contenido. */
	private void validate(UserItem.State s, UserItem.State before, HobbySummary hobby, ContentTypeSummary type,
			UUID userId) {
		if (s.inCollection()) {
			if (!hobby.moduleEnabled(HobbyRules.COLLECTION) || !type.collectible()) {
				throw ApiException.unprocessable("module-disabled", "Collection is not available for this item");
			}
			if (before == null || !before.inCollection()) {
				entitlements.requireBelowLimit(userId, MAX_ITEMS, userItems.countInCollection(userId));
			}
		}
		if (s.inWishlist() && !hobby.moduleEnabled(HobbyRules.WISHLIST)) {
			throw ApiException.unprocessable("module-disabled", "Wishlist is not available for this item");
		}
		if (s.trackingStatus() != null) {
			if (!hobby.moduleEnabled(HobbyRules.TRACKING) || !type.trackable()) {
				throw ApiException.unprocessable("module-disabled", "Tracking is not available for this item");
			}
			// Solo los estados de su tipo: un anime no se puede estar «jugando» (ADR-163)
			boolean known = rules.trackingStates(hobby, type.code())
				.stream()
				.anyMatch(t -> t.code().equals(s.trackingStatus()));
			if (!known) {
				throw ApiException.badRequest("invalid-tracking-status", "Unknown tracking status: " + s.trackingStatus());
			}
		}
		check(s.wishlistPriority() == null || (s.wishlistPriority() >= 1 && s.wishlistPriority() <= 5),
				"wishlistPriority: 1-5");
		check(s.personalRating() == null || (s.personalRating() >= 1 && s.personalRating() <= 10),
				"personalRating: 1-10");
		check(s.quantity() >= 1 && s.quantity() <= 100_000, "quantity: 1-100000");
		check(s.purchasePriceCents() == null || s.purchasePriceCents() >= 0, "purchasePriceCents: >= 0");
		check(s.currency() == null || CURRENCY.matcher(s.currency()).matches(), "currency: ISO 4217 code");
		check(s.notes() == null || s.notes().length() <= 5000, "notes: maximum 5000 characters");
		check(s.startedAt() == null || s.finishedAt() == null || !s.finishedAt().isBefore(s.startedAt()),
				"finishedAt: must not be before startedAt");
		Object percent = s.progress().get("percent");
		check(percent == null || (percent instanceof Number p && p.doubleValue() >= 0 && p.doubleValue() <= 100),
				"progress.percent: 0-100");
		// Datos propios: hasta 20 pares nombre-valor de texto, número o sí/no
		Map<String, Object> custom = s.customAttributes() == null ? Map.of() : s.customAttributes();
		check(custom.size() <= 20, "customAttributes: maximum 20 entries");
		for (Map.Entry<String, Object> e : custom.entrySet()) {
			check(e.getKey() != null && !e.getKey().isBlank() && e.getKey().length() <= 50,
					"customAttributes: names of 1-50 characters");
			Object v = e.getValue();
			check(v == null || v instanceof Number || v instanceof Boolean || (v instanceof String str && str.length() <= 500),
					"customAttributes: values must be text (500 characters), numbers or booleans");
		}
	}

	/**
	 * Lo que todavía no ha salido no se puede estar usando ni haber terminado: solo dejarlo pendiente
	 * (ADR-178). Un estado que ya tuviera de antes no impide guardar lo demás.
	 */
	private void checkReleased(ItemSummary item, UserItem.State next, UserItem.State before) {
		String status = next.trackingStatus();
		if (status != null && (before == null || !status.equals(before.trackingStatus()))
				&& !TrackingStates.same(TrackingStates.PLANNED, status) && ReleaseReminderService.upcoming(item, clock)) {
			throw ApiException.unprocessable("item-not-released", "The item is not out yet: it can only be planned");
		}
	}

	/**
	 * Lo que viene de otra app o de un fichero, ajustado a un item que todavía no ha salido: pendiente,
	 * sin progreso ni fechas (ADR-178). Los demás, tal cual.
	 */
	UserItemRequest untilRelease(UUID itemId, UserItemRequest r) {
		if (r.trackingStatus() == null || r.trackingStatus().isBlank()
				|| TrackingStates.same(TrackingStates.PLANNED, r.trackingStatus())) {
			return r;
		}
		ItemSummary item = itemCatalog.find(itemId).orElse(null);
		if (item == null || !ReleaseReminderService.upcoming(item, clock)) {
			return r;
		}
		String type = rules.contentType(item.contentTypeId()).map(ContentTypeSummary::code).orElse(null);
		String planned = rules.activeHobby(item.hobbyId())
			.flatMap(h -> rules.trackingStates(h, type)
				.stream()
				.map(HobbyRules.TrackingState::code)
				.filter(c -> TrackingStates.same(TrackingStates.PLANNED, c))
				.findFirst())
			.orElse(null);
		return new UserItemRequest(r.inCollection(), r.inWishlist(), r.wishlistPriority(), planned, null, r.quantity(),
				r.condition(), r.acquiredAt(), r.purchasePriceCents(), r.currency(), r.personalRating(), r.notes(),
				r.customAttributes(), r.visibility(), null, null, r.editionId(), r.clearEdition(), r.forTrade(),
				r.languages(), r.location());
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw ApiException.badRequest("validation", message);
		}
	}

	private void publishEvents(UUID userId, ItemSummary item, HobbySummary hobby, UserItem.State before,
			UserItem.State next) {
		boolean privateEntry = next.visibility() == UserItem.Visibility.PRIVATE;
		if (next.inCollection() && (before == null || !before.inCollection())) {
			events.publishEvent(new ItemAddedToCollection(userId, item.id(), item.hobbyId(), privateEntry));
		}
		if (next.inWishlist() && (before == null || !before.inWishlist())) {
			events.publishEvent(new ItemAddedToWishlist(userId, item.id(), item.hobbyId(), privateEntry));
		}
		String old = before == null ? null : before.trackingStatus();
		if (!Objects.equals(old, next.trackingStatus())) {
			String typeCode = rules.contentType(item.contentTypeId()).map(ContentTypeSummary::code).orElse(null);
			Map<String, String> label = rules.trackingStates(hobby, typeCode)
				.stream()
				.filter(t -> t.code().equals(next.trackingStatus()))
				.findFirst()
				.map(HobbyRules.TrackingState::label)
				.orElse(Map.of());
			events.publishEvent(new TrackingStatusChanged(userId, item.id(), item.hobbyId(), old, next.trackingStatus(),
					label, privateEntry));
		}
	}

	private Comparator<UserItem> comparator(String sort, Map<UUID, ItemSummary> items) {
		// El título y el precio se preparan una vez por ficha, no en cada comparación
		Map<UUID, String> titles = new HashMap<>();
		Comparator<UserItem> byTitle = Comparator.comparing(u -> titles.computeIfAbsent(u.getItemId(),
				id -> ItemRefs.title(items.get(id)).toLowerCase(Locale.ROOT)));
		Map<UUID, Long> prices = new HashMap<>();
		Comparator<UserItem> chosen = switch (sort == null ? "updated" : sort) {
			case "title" -> byTitle;
			case "priority" -> Comparator
				.comparing((UserItem u) -> u.getWishlistPriority() == null ? 0 : u.getWishlistPriority())
				.reversed()
				.thenComparing(byTitle);
			case "rating" -> Comparator
				.comparing((UserItem u) -> u.getPersonalRating() == null ? 0 : u.getPersonalRating())
				.reversed()
				.thenComparing(byTitle);
			case "quantity" -> Comparator.comparing(UserItem::getQuantity).reversed().thenComparing(byTitle);
			case "price" -> Comparator
				.comparing((UserItem u) -> prices.computeIfAbsent(u.getItemId(),
						id -> itemCatalog.marketCents(items.get(id)).orElse(-1L)))
				.reversed()
				.thenComparing(byTitle);
			// Lo que se lleva a vender, lo primero
			case "sale" -> Comparator.comparing(UserItem::isForSale).reversed().thenComparing(byTitle);
			case "added" -> Comparator.comparing(UserItem::getCreatedAt, Comparator.reverseOrder());
			case "updated" -> Comparator.comparing(UserItem::getUpdatedAt, Comparator.reverseOrder());
			default -> throw ApiException.badRequest("invalid-sort", "Unknown sort: " + sort);
		};
		// Lo importado de golpe comparte fecha: sin desempate, una ficha podía salir en dos páginas (ADR-342)
		return chosen.thenComparing(UserItem::getId);
	}

	private static <E, T> PageResponse<T> page(List<E> all, int page, int size, java.util.function.Function<E, T> mapper) {
		int s = size <= 0 ? 24 : Math.min(size, 100);
		int p = Math.max(0, page);
		int from = Math.min(all.size(), p * s);
		int to = Math.min(all.size(), from + s);
		List<T> content = all.subList(from, to).stream().map(mapper).toList();
		return new PageResponse<>(content, p, s, all.size(), (all.size() + s - 1) / s);
	}

	private UserItemView view(UserItem u, ItemSummary item, String editionLabel) {
		return new UserItemView(u.getItemId(), true, item == null ? null : refs.ref(item), u.isInCollection(),
				u.isInWishlist(), toInt(u.getWishlistPriority()), u.getTrackingStatus(), u.getProgress(),
				u.getQuantity(), u.getCondition() == null ? null : u.getCondition().name(), u.getAcquiredAt(),
				u.getPurchasePriceCents(), u.getCurrency(), toInt(u.getPersonalRating()), u.getNotes(),
				u.getVisibility() == null ? null : u.getVisibility().name(), u.getStartedAt(), u.getFinishedAt(),
				u.getUpdatedAt(), u.getVersion(), u.getCustomAttributes(), u.getEditionId(), editionLabel, u.isForTrade(), u.isForSale(),
				units(item), new TreeMap<>(u.getLanguages()), isCard(u.getContentTypeId()) ? CardLanguages.CODES : List.of(),
				u.getLocation());
	}

	private UserItemView emptyView(ItemSummary item) {
		return new UserItemView(item.id(), false, refs.ref(item), false, false, null, null, new HashMap<>(), 1, null,
				null, null, null, null, null, null, null, null, null, 0, new HashMap<>(), null, null, false, false, units(item),
				Map.of(), isCard(item.contentTypeId()) ? CardLanguages.CODES : List.of(), null);
	}

	private static Integer toInt(Short value) {
		return value == null ? null : value.intValue();
	}

}
