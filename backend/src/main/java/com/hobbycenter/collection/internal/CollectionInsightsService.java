package com.hobbycenter.collection.internal;

import java.util.ArrayList;
import java.util.Comparator;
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
import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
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

	CollectionInsightsService(UserItemRepository userItems, ItemRefs refs, HobbyRules rules, JdbcClient jdbc) {
		this.userItems = userItems;
		this.refs = refs;
		this.rules = rules;
		this.jdbc = jdbc;
	}

	@Override
	public Summary summary(UUID userId, UUID hobbyId, boolean publicView) {
		List<UserItem> rows = rows(userId, hobbyId, publicView);
		long collection = 0;
		long quantity = 0;
		long wishlist = 0;
		long tracked = 0;
		Map<String, Long> values = new TreeMap<>();
		Set<UUID> hobbies = new HashSet<>();
		for (UserItem u : rows) {
			hobbies.add(u.getHobbyId());
			if (u.isInCollection()) {
				collection++;
				quantity += u.getQuantity();
				if (!publicView && u.getPurchasePriceCents() != null) {
					values.merge(u.getCurrency() == null ? "EUR" : u.getCurrency(),
							u.getPurchasePriceCents() * u.getQuantity(), Long::sum);
				}
			}
			if (u.isInWishlist()) {
				wishlist++;
			}
			if (u.getTrackingStatus() != null) {
				tracked++;
			}
		}
		return new Summary(collection, quantity, wishlist, tracked, values, hobbies.size());
	}

	@Override
	public List<Entry> entries(UUID userId, UUID hobbyId, Kind kind, String trackingStatus, int limit,
			boolean publicView) {
		Stream<UserItem> rows = rows(userId, hobbyId, publicView).stream();
		rows = switch (kind) {
			case TRACKING -> rows.filter(u -> u.getTrackingStatus() != null && u.getTrackingStatus().equals(trackingStatus))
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
			Object percent = u.getProgress().get("percent");
			result.add(new Entry(ref.id(), ref.title(), ref.hobby(), ref.contentType(), ref.coverUrl(),
					u.getWishlistPriority() == null ? null : (int) u.getWishlistPriority(), u.getTrackingStatus(),
					percent instanceof Number n ? n.intValue() : null,
					kind == Kind.RECENT_COLLECTION ? u.getCreatedAt() : u.getUpdatedAt()));
		}
		return result;
	}

	@Override
	public List<StatusCount> statusCounts(UUID userId, UUID hobbyId, boolean publicView) {
		List<UserItem> rows = rows(userId, hobbyId, publicView);
		Map<String, Long> counts = new LinkedHashMap<>();
		rows.stream()
			.filter(u -> u.getTrackingStatus() != null)
			.forEach(u -> counts.merge(u.getTrackingStatus(), 1L, Long::sum));
		// Orden y etiquetas: estados del hobby (o de los hobbies con items, en orden)
		Set<UUID> hobbyIds = new LinkedHashSet<>();
		if (hobbyId != null) {
			hobbyIds.add(hobbyId);
		}
		rows.stream().filter(u -> u.getTrackingStatus() != null).forEach(u -> hobbyIds.add(u.getHobbyId()));
		Map<String, HobbyRules.TrackingState> states = new LinkedHashMap<>();
		for (UUID id : hobbyIds) {
			rules.activeHobby(id)
				.filter(h -> h.moduleEnabled(HobbyRules.TRACKING))
				.ifPresent(h -> rules.trackingStates(h).forEach(s -> states.putIfAbsent(s.code(), s)));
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

	@Override
	public List<StatusCount> trackingStates(UUID hobbyId) {
		Map<String, HobbyRules.TrackingState> states = new LinkedHashMap<>();
		rules.activeHobbies()
			.stream()
			.filter(h -> hobbyId == null || h.id().equals(hobbyId))
			.filter(h -> h.moduleEnabled(HobbyRules.TRACKING))
			.forEach(h -> rules.trackingStates(h).forEach(s -> states.putIfAbsent(s.code(), s)));
		if (states.isEmpty() && hobbyId == null) {
			HobbyRules.DEFAULT_STATES.forEach(s -> states.put(s.code(), s));
		}
		return states.values().stream().map(s -> new StatusCount(s.code(), s.label(), 0)).toList();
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
	public YearCounts yearCounts(UUID userId, UUID hobbyId, int year) {
		long added = 0;
		long completed = 0;
		for (UserItem u : rows(userId, hobbyId, false)) {
			if (u.isInCollection()) {
				java.time.LocalDate since = u.getAcquiredAt() != null ? u.getAcquiredAt()
						: u.getCreatedAt().atZone(java.time.ZoneOffset.UTC).toLocalDate();
				if (since.getYear() == year) {
					added++;
				}
			}
			if (COMPLETED.equals(u.getTrackingStatus())) {
				java.time.LocalDate done = u.getFinishedAt() != null ? u.getFinishedAt()
						: u.getUpdatedAt().atZone(java.time.ZoneOffset.UTC).toLocalDate();
				if (done.getYear() == year) {
					completed++;
				}
			}
		}
		var query = jdbc.sql("SELECT count(*) FROM activity_logs WHERE user_id = :u AND day >= :from AND day < :to"
				+ (hobbyId == null ? "" : " AND hobby_id = :h"))
			.param("u", userId)
			.param("from", java.sql.Date.valueOf(java.time.LocalDate.of(year, 1, 1)))
			.param("to", java.sql.Date.valueOf(java.time.LocalDate.of(year + 1, 1, 1)));
		if (hobbyId != null) {
			query = query.param("h", hobbyId);
		}
		return new YearCounts(added, completed, query.query(Long.class).single());
	}

	@Override
	public Stats stats(UUID userId, boolean publicView, java.time.LocalDate today) {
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
			if (!publicView && u.isInCollection() && u.getPurchasePriceCents() != null) {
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
			boolean completed = COMPLETED.equals(u.getTrackingStatus());
			if (u.isInCollection()) {
				c[0]++;
				String month = java.time.YearMonth.from(u.getCreatedAt().atZone(java.time.ZoneOffset.UTC)).toString();
				months.computeIfPresent(month, (k, v) -> v + 1);
			}
			if (u.isInWishlist()) {
				c[1]++;
			}
			if (u.getTrackingStatus() != null) {
				c[2]++;
			}
			if (completed) {
				c[3]++;
				if (u.getFinishedAt() != null) {
					completedPerYear.merge(u.getFinishedAt().getYear(), 1L, Long::sum);
				}
			}
			if (u.getPersonalRating() != null) {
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

	/** Código de estado de seguimiento «terminado» (común a los hobbies con seguimiento). */
	private static final String COMPLETED = "COMPLETED";

	private List<UserItem> rows(UUID userId, UUID hobbyId, boolean publicView) {
		List<UserItem> rows = hobbyId == null ? userItems.findByUser(userId)
				: userItems.findByUserAndHobby(userId, hobbyId);
		return rows.stream()
			.filter(u -> rules.activeHobby(u.getHobbyId()).isPresent())
			.filter(u -> !publicView || u.getVisibility() != UserItem.Visibility.PRIVATE)
			.toList();
	}

}
