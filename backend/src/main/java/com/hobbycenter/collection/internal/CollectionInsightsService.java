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

	private List<UserItem> rows(UUID userId, UUID hobbyId, boolean publicView) {
		List<UserItem> rows = hobbyId == null ? userItems.findByUser(userId)
				: userItems.findByUserAndHobby(userId, hobbyId);
		return rows.stream()
			.filter(u -> rules.activeHobby(u.getHobbyId()).isPresent())
			.filter(u -> !publicView || u.getVisibility() != UserItem.Visibility.PRIVATE)
			.toList();
	}

}
