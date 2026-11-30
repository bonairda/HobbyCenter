package com.hobbycenter.collection.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.shared.web.ApiException;

/**
 * Series y sets por completar (ADR-101): a partir de las relaciones del catálogo («forma parte de»,
 * «expansión de», «contiene»), cuántos items de cada serie tiene la persona y cuáles le faltan.
 */
@Service
public class SeriesService {

	/** Faltantes que se devuelven por serie (el total sí es exacto). */
	static final int MAX_MISSING = 60;

	record MissingItem(CollectionItemRef item, boolean inWishlist) {
	}

	record SeriesProgress(CollectionItemRef series, int owned, int total, List<MissingItem> missing) {
	}

	private final UserItemRepository userItems;

	private final ItemCatalog catalog;

	private final ItemRefs refs;

	private final HobbyRules rules;

	private final CollectionService collection;

	SeriesService(UserItemRepository userItems, ItemCatalog catalog, ItemRefs refs, HobbyRules rules,
			CollectionService collection) {
		this.userItems = userItems;
		this.catalog = catalog;
		this.refs = refs;
		this.rules = rules;
		this.collection = collection;
	}

	/** Series con al menos un item en la colección, de la más cerca de completarse a la más lejos. */
	@Transactional(readOnly = true)
	List<SeriesProgress> mySeries(UUID userId, String hobby) {
		List<UserItem> rows = collection.rows(userId, hobby);
		HobbyRules.Visibility vis = rules.visibility();
		Set<UUID> owned = rows.stream().filter(vis::inCollection).map(UserItem::getItemId).collect(Collectors.toSet());
		Set<UUID> wished = rows.stream().filter(vis::inWishlist).map(UserItem::getItemId).collect(Collectors.toSet());
		Set<UUID> seriesIds = new HashSet<>();
		catalog.seriesOf(owned).values().forEach(seriesIds::addAll);
		Map<UUID, List<UUID>> members = catalog.seriesMembers(seriesIds);
		Set<UUID> needed = new HashSet<>(members.keySet());
		members.values().forEach(needed::addAll);
		Map<UUID, ItemSummary> items = refs.summaries(needed);
		Map<UUID, CollectionItemRef> refCache = new HashMap<>();
		List<SeriesProgress> out = new ArrayList<>();
		members.forEach((seriesId, list) -> {
			ItemSummary series = items.get(seriesId);
			if (series == null || !series.published() || list.isEmpty()) {
				return;
			}
			int have = (int) list.stream().filter(owned::contains).count();
			if (have == 0) {
				return;
			}
			List<MissingItem> missing = list.stream()
				.filter(id -> !owned.contains(id) && items.containsKey(id))
				.limit(MAX_MISSING)
				.map(id -> new MissingItem(refCache.computeIfAbsent(id, k -> refs.ref(items.get(k))), wished.contains(id)))
				.toList();
			out.add(new SeriesProgress(refs.ref(series), have, list.size(), missing));
		});
		out.sort(Comparator.<SeriesProgress>comparingDouble(s -> -(double) s.owned() / s.total())
			.thenComparing(s -> s.series().title(), String.CASE_INSENSITIVE_ORDER));
		return out;
	}

	/** Añade a la wishlist lo que falta de una serie (lo que ya estaba no se toca). Devuelve cuántos. */
	@Transactional
	int wishlistMissing(UUID userId, UUID seriesId) {
		List<UUID> list = catalog.seriesMembers(List.of(seriesId)).get(seriesId);
		if (list == null || list.isEmpty()) {
			throw ApiException.notFound("Series");
		}
		HobbyRules.Visibility vis = rules.visibility();
		Set<UUID> already = new HashSet<>();
		userItems.findByUser(userId)
			.stream()
			.filter(u -> vis.inCollection(u) || vis.inWishlist(u))
			.forEach(u -> already.add(u.getItemId()));
		int added = 0;
		for (UUID id : list) {
			if (already.contains(id)) {
				continue;
			}
			collection.save(userId, id, new UserItemRequest(null, true, null, null, null, null, null, null, null, null,
					null, null, null, null, null, null), false, null);
			added++;
		}
		return added;
	}

}
