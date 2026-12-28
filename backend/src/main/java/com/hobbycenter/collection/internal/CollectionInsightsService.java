package com.hobbycenter.collection.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.TrackingStates;
import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.configuration.HobbyCatalog.ProgressUnit;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog.ItemSummary;

/** Implementación de {@link CollectionInsights} sobre las relaciones del usuario (en memoria, ADR-037). */
@Service
@Transactional(readOnly = true)
class CollectionInsightsService implements CollectionInsights {

	private final UserItemRepository userItems;

	private final ItemRefs refs;

	private final HobbyRules rules;

	private final JdbcClient jdbc;

	private final org.springframework.beans.factory.ObjectProvider<SetService> sets;

	private final MoneyService money;

	private final ValuationService valuations;

	private final com.hobbycenter.content.ItemCatalog items;

	CollectionInsightsService(UserItemRepository userItems, ItemRefs refs, HobbyRules rules, JdbcClient jdbc,
			org.springframework.beans.factory.ObjectProvider<SetService> sets, MoneyService money,
			ValuationService valuations, com.hobbycenter.content.ItemCatalog items) {
		this.items = items;
		this.valuations = valuations;
		this.money = money;
		this.sets = sets;
		this.userItems = userItems;
		this.refs = refs;
		this.rules = rules;
		this.jdbc = jdbc;
	}

	@Override
	public MoneyTrend money(UUID userId, UUID hobbyId, String part, String period) {
		MoneyService.Period p = java.util.Arrays.stream(MoneyService.Period.values())
			.filter(v -> v.name().equals(period))
			.findFirst()
			.orElse(MoneyService.Period.MONTH);
		MoneyService.CollectionMoneyView v = money.of(userId, hobbyId, part, p, null);
		return new MoneyTrend(v.currency(), p.name(), v.spentCents(), v.previousCents(), v.valueCents(),
				v.valueChangeCents(), v.totalPaidCents(),
				v.periods().stream().map(b -> new MoneyPoint(b.start(), b.spentCents(), b.valueCents())).toList());
	}

	@Override
	public long completedSets(UUID userId, UUID hobbyId) {
		return sets.getObject().completedOfficial(userId, hobbyId);
	}

	@Override
	public Summary summary(UUID userId, UUID hobbyId, String part, boolean publicView) {
		if (part != null) {
			return summary(rows(userId, hobbyId, part, publicView), publicView);
		}
		// Se suma en la base de datos: los logros lo piden por cada hobby y tras cada cambio (ADR-208)
		long collection = 0;
		long quantity = 0;
		long wishlist = 0;
		long tracked = 0;
		Map<String, Long> values = new TreeMap<>();
		Set<UUID> hobbies = new HashSet<>();
		record Row(UUID hobby, String currency, long collection, long quantity, long wishlist, long tracked, Long paid) {
		}
		for (Row r : counted("""
				SELECT hobby_id, coalesce(currency, 'EUR') AS currency, count(*) FILTER (WHERE in_collection) AS collection,
				       coalesce(sum(quantity) FILTER (WHERE in_collection), 0) AS quantity,
				       count(*) FILTER (WHERE in_wishlist) AS wishlist, count(tracking_status) AS tracked,
				       sum(purchase_price_cents * quantity) FILTER (WHERE in_collection) AS paid
				FROM user_items""", "GROUP BY 1, 2", userId, hobbyId, publicView)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3), rs.getLong(4),
					rs.getLong(5), rs.getLong(6), rs.getObject(7) == null ? null : rs.getLong(7)))
			.list()) {
			if (rules.activeHobby(r.hobby()).isEmpty()) {
				continue;
			}
			hobbies.add(r.hobby());
			collection += r.collection();
			quantity += r.quantity();
			wishlist += r.wishlist();
			tracked += r.tracked();
			if (!publicView && r.paid() != null) {
				values.merge(r.currency(), r.paid(), Long::sum);
			}
		}
		return new Summary(collection, quantity, wishlist, tracked, values, hobbies.size());
	}

	/** Lo mismo, de unas filas ya filtradas por categoría. */
	private static Summary summary(List<UserItem> rows, boolean publicView) {
		List<UserItem> owned = rows.stream().filter(UserItem::isInCollection).toList();
		Map<String, Long> values = new TreeMap<>();
		if (!publicView) {
			owned.stream()
				.filter(u -> u.getPurchasePriceCents() != null)
				.forEach(u -> values.merge(u.getCurrency() == null ? "EUR" : u.getCurrency(),
						u.getPurchasePriceCents() * u.getQuantity(), Long::sum));
		}
		return new Summary(owned.size(), owned.stream().mapToLong(UserItem::getQuantity).sum(),
				rows.stream().filter(UserItem::isInWishlist).count(),
				rows.stream().filter(u -> u.getTrackingStatus() != null).count(), values, rows.isEmpty() ? 0 : 1);
	}

	/** Una consulta sobre lo que alguien tiene en un hobby (o en todos), sin traerse las filas. */
	private JdbcClient.StatementSpec counted(String select, String tail, UUID userId, UUID hobbyId, boolean publicView) {
		JdbcClient.StatementSpec q = jdbc
			.sql(select + " WHERE user_id = :u AND deleted_at IS NULL" + (hobbyId == null ? "" : " AND hobby_id = :h")
					+ (publicView ? " AND visibility IS DISTINCT FROM 'PRIVATE'" : "") + " " + tail)
			.param("u", userId);
		return hobbyId == null ? q : q.param("h", hobbyId);
	}

	@Override
	public List<Entry> entries(UUID userId, UUID hobbyId, String part, Kind kind, String trackingStatus, int limit,
			boolean publicView) {
		Stream<UserItem> rows = rows(userId, hobbyId, part, publicView).stream();
		rows = switch (kind) {
			case TRACKING -> rows
				.filter(trackingStatus == null ? u -> TrackingStates.same(TrackingStates.IN_PROGRESS, u.getTrackingStatus())
						: named(trackingState(userId, hobbyId, part, trackingStatus).orElse(null)))
				.sorted(Comparator.comparing(UserItem::getUpdatedAt, Comparator.reverseOrder()));
			case WISHLIST -> rows.filter(UserItem::isInWishlist)
				.sorted(Comparator
					.comparing((UserItem u) -> u.getWishlistPriority() == null ? 0 : (int) u.getWishlistPriority())
					.reversed()
					.thenComparing(UserItem::getUpdatedAt, Comparator.reverseOrder()));
			case RECENT_COLLECTION -> rows.filter(UserItem::isInCollection)
				.sorted(Comparator.comparing(UserItem::getCreatedAt, Comparator.reverseOrder()));
		};
		// Se piden algunos de más por si hay items despublicados que descartar
		List<UserItem> candidates = rows.limit(Math.max(1, limit) * 2L).toList();
		Map<UUID, ItemSummary> items = refs.summaries(candidates.stream().map(UserItem::getItemId).toList());
		List<Entry> result = new ArrayList<>();
		for (UserItem u : candidates) {
			ItemSummary item = items.get(u.getItemId());
			if (item == null || !item.published() || result.size() >= limit) {
				continue;
			}
			CollectionItemRef ref = refs.ref(item);
			result.add(new Entry(ref.id(), ref.title(), ref.hobby(), ref.contentType(), ref.coverUrl(),
					u.getWishlistPriority() == null ? null : (int) u.getWishlistPriority(), u.getTrackingStatus(),
					ProgressRules.percent(u.getProgress(), units(item), item.attributes()),
					kind == Kind.RECENT_COLLECTION ? u.getCreatedAt() : u.getUpdatedAt()));
		}
		return result;
	}

	private List<ProgressUnit> units(ItemSummary item) {
		return rules.activeHobby(item.hobbyId())
			.flatMap(h -> rules.contentType(item.contentTypeId()).map(t -> h.progressUnits(t.code())))
			.orElse(List.of());
	}

	/** El estado con el nombre que le da su hobby para ese tipo de contenido (ADR-163). */
	private Map<String, String> trackingLabel(UUID hobbyId, UUID contentTypeId, String status) {
		if (status == null) {
			return null;
		}
		String type = rules.contentType(contentTypeId).map(ContentTypeSummary::code).orElse(null);
		return rules.activeHobby(hobbyId)
			.flatMap(h -> rules.trackingStates(h, type).stream().filter(s -> s.code().equals(status)).findFirst())
			.map(HobbyRules.TrackingState::label)
			.orElse(null);
	}

	@Override
	public List<StatusCount> statusCounts(UUID userId, UUID hobbyId, boolean publicView) {
		record Row(UUID hobby, String status, long count) {
		}
		// En el orden de lo último que se tocó, que es el que decide qué hobby va primero
		List<Row> rows = counted("SELECT hobby_id, tracking_status, count(*) FROM user_items",
				"AND tracking_status IS NOT NULL GROUP BY 1, 2 ORDER BY max(updated_at) DESC", userId, hobbyId, publicView)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3)))
			.list()
			.stream()
			.filter(r -> rules.activeHobby(r.hobby()).isPresent())
			.toList();
		Map<String, Long> counts = new LinkedHashMap<>();
		rows.forEach(r -> counts.merge(hobbyId == null ? TrackingStates.common(r.status()) : r.status(), r.count(),
				Long::sum));
		// Orden y etiquetas: estados del hobby (o de los hobbies con items, en orden)
		Set<UUID> hobbyIds = new LinkedHashSet<>();
		if (hobbyId != null) {
			hobbyIds.add(hobbyId);
		}
		rows.forEach(r -> hobbyIds.add(r.hobby()));
		Map<String, HobbyRules.TrackingState> states = new LinkedHashMap<>();
		for (UUID id : hobbyIds) {
			rules.activeHobby(id)
				.filter(h -> h.moduleEnabled(HobbyRules.TRACKING))
				.ifPresent(h -> addStates(states, h, hobbyId == null));
		}
		List<StatusCount> result = new ArrayList<>();
		states.values().forEach(s -> result.add(new StatusCount(s.code(), s.label(), counts.getOrDefault(s.code(), 0L))));
		counts.forEach((code, count) -> {
			if (!states.containsKey(code)) {
				result.add(new StatusCount(code, Map.of("es", code), count));
			}
		});
		return result;
	}

	/** Con varios hobbies, los estados que significan lo mismo salen una vez (ADR-132). */
	private void addStates(Map<String, HobbyRules.TrackingState> states, HobbySummary hobby, boolean mixed) {
		for (HobbyRules.TrackingState s : rules.trackingStates(hobby)) {
			String code = mixed ? TrackingStates.common(s.code()) : s.code();
			states.putIfAbsent(code, mixed ? new HobbyRules.TrackingState(code, TrackingStates.label(code, s.label())) : s);
		}
	}

	/** Un estado se reconoce por su nombre: «Viendo» es el mismo en las series y en el anime. */
	private static String nameOf(Map<String, String> label) {
		if (label == null || label.isEmpty()) {
			return "";
		}
		return label.getOrDefault("es", label.values().iterator().next()).strip().toLowerCase(java.util.Locale.ROOT);
	}

	/** Los estados de cada tipo con seguimiento de esos hobbies, con el nombre que les da, en orden. */
	private List<StatusCount> statesOf(List<HobbySummary> hobbies, String part) {
		List<StatusCount> out = new ArrayList<>();
		for (HobbySummary h : hobbies) {
			if (!h.moduleEnabled(HobbyRules.TRACKING)) {
				continue;
			}
			// Una categoría solo tiene los estados de su tipo: en el manga, «Leyendo» y no «Viendo»
			String only = part == null ? null
					: items.parts(h.id()).stream().filter(p -> p.code().equals(part)).map(p -> p.type()).findFirst().orElse(null);
			List<String> types = rules.trackableTypes(h.id())
				.stream()
				.filter(t -> only == null || t.equals(only))
				.toList();
			// Primero por estado y luego por tipo: «Viendo» y «Leyendo» seguidos, antes que «Pendiente»
			for (HobbyRules.TrackingState s : rules.trackingStates(h)) {
				types.stream()
					.filter(s::appliesTo)
					.forEach(t -> out.add(new StatusCount(s.code() + "@" + h.slug() + ":" + t, s.forType(t).label(), 0)));
			}
		}
		return out;
	}

	private List<HobbySummary> scope(UUID hobbyId) {
		return rules.activeHobbies().stream().filter(h -> hobbyId == null || h.id().equals(hobbyId)).toList();
	}

	@Override
	public List<StatusCount> trackingStates(UUID hobbyId, String part) {
		Map<String, StatusCount> byName = new LinkedHashMap<>();
		statesOf(scope(hobbyId), part).forEach(s -> byName.putIfAbsent(nameOf(s.label()), s));
		return List.copyOf(byName.values());
	}

	@Override
	public java.util.Optional<StatusCount> trackingState(UUID userId, UUID hobbyId, String part, String chosen) {
		List<HobbySummary> hobbies = new ArrayList<>(scope(hobbyId));
		if (hobbyId == null) {
			List<String> followed = followedHobbies(userId).stream().map(FollowedHobby::slug).toList();
			hobbies.sort(Comparator.comparingInt((HobbySummary h) -> {
				int at = followed.indexOf(h.slug());
				return at < 0 ? Integer.MAX_VALUE : at;
			}));
		}
		List<StatusCount> states = statesOf(hobbies, part);
		String code = chosen == null || chosen.isBlank() ? TrackingStates.IN_PROGRESS : chosen;
		java.util.Optional<StatusCount> exact = states.stream().filter(s -> s.code().equals(code)).findFirst();
		if (exact.isPresent() || code.contains("@")) {
			return exact;
		}
		return states.stream()
			.filter(s -> bare(s).equals(code))
			.findFirst()
			.filter(s -> !TrackingStates.IN_PROGRESS.equals(code))
			.or(() -> states.stream().filter(s -> TrackingStates.same(bare(s), code)).findFirst());
	}

	private static String bare(StatusCount s) {
		return s.code().substring(0, s.code().indexOf('@'));
	}

	private java.util.function.Predicate<UserItem> named(StatusCount state) {
		if (state == null) {
			return u -> false;
		}
		String name = nameOf(state.label());
		return u -> name.equals(nameOf(trackingLabel(u.getHobbyId(), u.getContentTypeId(), u.getTrackingStatus())));
	}

	@Override
	public List<StatusCount> namedCounts(UUID userId, UUID hobbyId, String part, boolean publicView) {
		Map<String, Long> counts = new LinkedHashMap<>();
		rows(userId, hobbyId, part, publicView).stream()
			.map(u -> nameOf(trackingLabel(u.getHobbyId(), u.getContentTypeId(), u.getTrackingStatus())))
			.filter(n -> !n.isEmpty())
			.forEach(n -> counts.merge(n, 1L, Long::sum));
		return trackingStates(hobbyId, part).stream()
			.map(s -> new StatusCount(s.code(), s.label(), counts.getOrDefault(nameOf(s.label()), 0L)))
			.filter(s -> hobbyId != null || s.count() > 0)
			.toList();
	}

	@Override
	public List<FollowedHobby> followedHobbies(UUID userId) {
		List<UUID> ids = jdbc.sql("SELECT hobby_id FROM user_hobbies WHERE user_id = :u ORDER BY sort_order, followed_at")
			.param("u", userId)
			.query(UUID.class)
			.list();
		List<FollowedHobby> result = new ArrayList<>();
		for (UUID id : ids) {
			rules.activeHobby(id).ifPresent(h -> result.add(toFollowed(h)));
		}
		return result;
	}

	private static FollowedHobby toFollowed(HobbySummary h) {
		return new FollowedHobby(h.slug(), h.name(), h.icon(), h.color());
	}

	@Override
	public YearCounts yearCounts(UUID userId, UUID hobbyId, Set<UUID> contentTypes, int year) {
		long added = 0;
		long finished = 0;
		long completed = 0;
		for (UserItem u : rows(userId, hobbyId, false)) {
			if (!contentTypes.isEmpty() && !contentTypes.contains(u.getContentTypeId())) {
				continue;
			}
			if (addedIn(u, year)) {
				added++;
			}
			if (completedIn(u, year)) {
				finished++;
				if (TrackingStates.COMPLETED.equals(u.getTrackingStatus())) {
					completed++;
				}
			}
		}
		var query = jdbc.sql("SELECT count(*), coalesce(sum(duration_minutes), 0) FROM activity_logs WHERE user_id = :u AND day >= :from AND day < :to"
				+ (hobbyId == null ? "" : " AND hobby_id = :h"))
			.param("u", userId)
			.param("from", java.sql.Date.valueOf(java.time.LocalDate.of(year, 1, 1)))
			.param("to", java.sql.Date.valueOf(java.time.LocalDate.of(year + 1, 1, 1)));
		if (hobbyId != null) {
			query = query.param("h", hobbyId);
		}
		long[] logged = query.query((rs, n) -> new long[] { rs.getLong(1), rs.getLong(2) }).single();
		return new YearCounts(added, finished, completed, logged[0], logged[1]);
	}

	@Override
	public YearReview yearReview(UUID userId, UUID hobbyId, int year) {
		List<UserItem> rows = rows(userId, null, true);
		Map<UUID, long[]> perHobby = new LinkedHashMap<>();
		List<UserItem> finished = new ArrayList<>();
		for (UserItem u : rows) {
			if (addedIn(u, year)) {
				perHobby.computeIfAbsent(u.getHobbyId(), k -> new long[4])[0]++;
			}
			if (completedIn(u, year)) {
				perHobby.computeIfAbsent(u.getHobbyId(), k -> new long[4])[1]++;
				if (hobbyId == null || hobbyId.equals(u.getHobbyId())) {
					finished.add(u);
				}
			}
		}
		// Diario: solo las entradas públicas
		record Logged(UUID itemId, UUID hobbyId, long sessions, long minutes) {
		}
		List<Logged> logged = jdbc.sql("""
				SELECT item_id, hobby_id, count(*), coalesce(sum(duration_minutes), 0) FROM activity_logs
				WHERE user_id = :u AND visibility = 'PUBLIC' AND day >= :from AND day < :to
				GROUP BY item_id, hobby_id ORDER BY count(*) DESC
				""")
			.param("u", userId)
			.param("from", java.sql.Date.valueOf(java.time.LocalDate.of(year, 1, 1)))
			.param("to", java.sql.Date.valueOf(java.time.LocalDate.of(year + 1, 1, 1)))
			.query((rs, n) -> new Logged(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getLong(3),
					rs.getLong(4)))
			.list();
		for (Logged l : logged) {
			if (rules.activeHobby(l.hobbyId()).isPresent()) {
				long[] c = perHobby.computeIfAbsent(l.hobbyId(), k -> new long[4]);
				c[2] += l.sessions();
				c[3] += l.minutes();
			}
		}
		List<HobbyYear> hobbies = new ArrayList<>();
		perHobby.forEach((id, c) -> rules.activeHobby(id)
			.ifPresent(h -> hobbies.add(new HobbyYear(h.id(), h.slug(), h.name(), h.icon(), h.color(), c[0], c[1], c[2],
					c[3]))));
		hobbies.sort(Comparator.comparingLong((HobbyYear h) -> h.added() + h.completed() + h.sessions()).reversed());

		finished.sort(Comparator.comparing((UserItem u) -> completedDay(u)).reversed());
		List<UUID> needed = new ArrayList<>(finished.stream().map(UserItem::getItemId).toList());
		logged.forEach(l -> needed.add(l.itemId()));
		Map<UUID, ItemSummary> items = refs.summaries(needed);
		List<Entry> done = new ArrayList<>();
		for (UserItem u : finished) {
			ItemSummary item = items.get(u.getItemId());
			if (item != null && item.published() && done.size() < 12) {
				done.add(entry(item, u.getTrackingStatus(), completedDay(u).atStartOfDay(java.time.ZoneOffset.UTC).toInstant()));
			}
		}
		List<TopItem> top = new ArrayList<>();
		for (Logged l : logged) {
			ItemSummary item = items.get(l.itemId());
			if (item != null && item.published() && top.size() < 5
					&& (hobbyId == null || hobbyId.equals(l.hobbyId())) && rules.activeHobby(l.hobbyId()).isPresent()) {
				top.add(new TopItem(entry(item, null, null), l.sessions()));
			}
		}
		return new YearReview(hobbies, done, top);
	}

	private Entry entry(ItemSummary item, String status, java.time.Instant since) {
		CollectionItemRef ref = refs.ref(item);
		return new Entry(ref.id(), ref.title(), ref.hobby(), ref.contentType(), ref.coverUrl(), null, status, null,
				since);
	}

	/** Añadido a la colección ese año (por fecha de compra o, si no la tiene, de alta). */
	private static boolean addedIn(UserItem u, int year) {
		if (!u.isInCollection()) {
			return false;
		}
		java.time.LocalDate since = u.getAcquiredAt() != null ? u.getAcquiredAt()
				: u.getCreatedAt().atZone(java.time.ZoneOffset.UTC).toLocalDate();
		return since.getYear() == year;
	}

	/** Terminado ese año (por fecha de fin o, si no la tiene, de la última modificación). */
	private static boolean completedIn(UserItem u, int year) {
		return TrackingStates.done(u.getTrackingStatus()) && completedDay(u).getYear() == year;
	}

	private static java.time.LocalDate completedDay(UserItem u) {
		return u.getFinishedAt() != null ? u.getFinishedAt()
				: u.getUpdatedAt().atZone(java.time.ZoneOffset.UTC).toLocalDate();
	}

	@Override
	public List<UUID> ownedHobbies(UUID userId) {
		return jdbc.sql("""
				SELECT hobby_id FROM user_items WHERE user_id = :u AND in_collection AND deleted_at IS NULL
				GROUP BY hobby_id ORDER BY count(*) DESC
				""").param("u", userId).query(UUID.class).list();
	}

	@Override
	public Stats stats(UUID userId, UUID hobbyId, boolean publicView, java.time.LocalDate today) {
		List<UserItem> rows = rows(userId, null, publicView);
		Map<UUID, long[]> perHobby = new LinkedHashMap<>();
		Map<String, Long> months = new LinkedHashMap<>();
		java.time.YearMonth current = java.time.YearMonth.from(today);
		for (int i = 11; i >= 0; i--) {
			months.put(current.minusMonths(i).toString(), 0L);
		}
		Map<Integer, Long> completedPerYear = new TreeMap<>();
		Map<Integer, Long> ratings = new TreeMap<>();
		Map<UUID, Map<String, Long>> valueByHobby = new LinkedHashMap<>();
		Map<String, Map<String, Long>> spentPerMonth = new LinkedHashMap<>();
		months.keySet().forEach(m -> spentPerMonth.put(m, new TreeMap<>()));
		for (UserItem u : rows) {
			boolean chosen = hobbyId == null || hobbyId.equals(u.getHobbyId());
			if (chosen && !publicView && u.isInCollection() && u.getPurchasePriceCents() != null) {
				String currency = u.getCurrency() == null ? "EUR" : u.getCurrency();
				long amount = u.getPurchasePriceCents() * u.getQuantity();
				valueByHobby.computeIfAbsent(u.getHobbyId(), k -> new TreeMap<>()).merge(currency, amount, Long::sum);
				String month = u.getAcquiredAt() != null ? java.time.YearMonth.from(u.getAcquiredAt()).toString()
						: java.time.YearMonth.from(u.getCreatedAt().atZone(java.time.ZoneOffset.UTC)).toString();
				Map<String, Long> bucket = spentPerMonth.get(month);
				if (bucket != null) {
					bucket.merge(currency, amount, Long::sum);
				}
			}
			long[] c = perHobby.computeIfAbsent(u.getHobbyId(), k -> new long[4]);
			boolean completed = TrackingStates.done(u.getTrackingStatus());
			if (u.isInCollection()) {
				c[0]++;
				String month = java.time.YearMonth.from(u.getCreatedAt().atZone(java.time.ZoneOffset.UTC)).toString();
				if (chosen) {
					months.computeIfPresent(month, (k, v) -> v + 1);
				}
			}
			if (u.isInWishlist()) {
				c[1]++;
			}
			if (u.getTrackingStatus() != null) {
				c[2]++;
			}
			if (completed) {
				c[3]++;
				if (chosen && u.getFinishedAt() != null) {
					completedPerYear.merge(u.getFinishedAt().getYear(), 1L, Long::sum);
				}
			}
			if (chosen && u.getPersonalRating() != null) {
				ratings.merge((int) u.getPersonalRating(), 1L, Long::sum);
			}
		}
		List<HobbyStats> hobbies = new ArrayList<>();
		perHobby.forEach((id, c) -> rules.activeHobby(id)
			.ifPresent(h -> hobbies.add(new HobbyStats(h.id(), h.slug(), h.name(), h.icon(), h.color(), c[0], c[1], c[2], c[3]))));
		hobbies.sort(Comparator.comparingLong(HobbyStats::collectionCount).reversed());
		return new Stats(hobbies, months, completedPerYear, ratings, valueByHobby,
				publicView ? Map.of() : spentPerMonth);
	}

	@Override
	public Map<UUID, Owned> owned(UUID userId, java.util.Collection<UUID> itemIds) {
		if (itemIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, Owned> out = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT id, item_id, hobby_id, quantity, condition FROM user_items
				WHERE user_id = :u AND item_id IN (:items) AND in_collection AND deleted_at IS NULL
				""")
			.param("u", userId)
			.param("items", itemIds)
			.query((rs, n) -> new Owned(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
					rs.getObject("hobby_id", UUID.class), rs.getInt("quantity"), rs.getString("condition")))
			.list()
			.forEach(o -> out.put(o.itemId(), o));
		return out;
	}

	@Override
	public Map<UUID, String> trackingStatuses(UUID userId, java.util.Collection<UUID> itemIds) {
		Map<UUID, String> out = new java.util.HashMap<>();
		if (!itemIds.isEmpty()) {
			jdbc.sql("""
				SELECT item_id, tracking_status FROM user_items
				WHERE user_id = :u AND item_id IN (:items) AND tracking_status IS NOT NULL AND deleted_at IS NULL
				""").param("u", userId).param("items", itemIds).query(rs -> {
				out.put(rs.getObject("item_id", UUID.class), rs.getString("tracking_status"));
			});
		}
		return out;
	}

	@Override
	public List<Purchase> purchases(UUID userId, UUID itemId) {
		return jdbc.sql("""
				SELECT item_id, quantity, purchase_price_cents, coalesce(currency, 'EUR') AS currency,
				       coalesce(acquired_at, created_at::date) AS day
				FROM user_items
				WHERE user_id = :u AND in_collection AND deleted_at IS NULL AND purchase_price_cents IS NOT NULL
				  AND (CAST(:item AS uuid) IS NULL OR item_id = CAST(:item AS uuid))
				ORDER BY created_at
				""")
			.param("u", userId)
			.param("item", itemId, java.sql.Types.OTHER)
			.query((rs, n) -> new Purchase(rs.getObject("item_id", UUID.class), rs.getInt("quantity"),
					rs.getLong("purchase_price_cents"), rs.getString("currency").trim(),
					rs.getObject("day", java.time.LocalDate.class)))
			.list();
	}

	@Override
	public List<Holding> holdings(UUID userId, UUID hobbyId) {
		return rows(userId, hobbyId, false).stream()
			.filter(UserItem::isInCollection)
			.map(u -> new Holding(u.getItemId(), u.getQuantity(), u.getLanguages(), u.getPurchasePriceCents(),
					u.getCurrency() == null ? "EUR" : u.getCurrency(), u.getAcquiredAt() != null ? u.getAcquiredAt()
							: u.getCreatedAt().atZone(java.time.ZoneOffset.UTC).toLocalDate()))
			.toList();
	}

	@Override
	public Map<UUID, ItemValue> values(java.util.Collection<UUID> itemIds) {
		Map<UUID, UUID> plain = new HashMap<>();
		itemIds.forEach(i -> plain.put(i, null));
		Map<UUID, ItemValue> out = new HashMap<>();
		valuations.estimates(plain).forEach((id, e) -> out.put(id, new ItemValue(e.valueCents(), e.currency())));
		return out;
	}

	private List<UserItem> rows(UUID userId, UUID hobbyId, String part, boolean publicView) {
		List<UserItem> rows = rows(userId, hobbyId, publicView);
		if (part == null || hobbyId == null) {
			return rows;
		}
		Set<UUID> in = items.inPart(rows.stream().map(UserItem::getItemId).toList(), hobbyId, part);
		return rows.stream().filter(u -> in.contains(u.getItemId())).toList();
	}

	private List<UserItem> rows(UUID userId, UUID hobbyId, boolean publicView) {
		List<UserItem> rows = hobbyId == null ? userItems.findByUser(userId)
				: userItems.findByUserAndHobby(userId, hobbyId);
		return rows.stream()
			.filter(u -> rules.activeHobby(u.getHobbyId()).isPresent())
			.filter(u -> !publicView || u.getVisibility() != UserItem.Visibility.PRIVATE)
			.toList();
	}

}
