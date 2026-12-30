package com.hobbycenter.collection.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionTransfers;
import com.hobbycenter.collection.TrackingStates;
import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;
import com.hobbycenter.content.ItemCatalog;

@Service
@Transactional
class CollectionTransfersService implements CollectionTransfers {

	private final CollectionService collection;

	private final UserItemRepository userItems;

	private final ItemCatalog items;

	private final HobbyRules rules;

	private final JdbcClient jdbc;

	private final ImportAnswers answers;

	private final Clock clock;

	CollectionTransfersService(CollectionService collection, UserItemRepository userItems, ItemCatalog items,
			HobbyRules rules, JdbcClient jdbc, ImportAnswers answers, Clock clock) {
		this.clock = clock;
		this.answers = answers;
		this.jdbc = jdbc;
		this.items = items;
		this.rules = rules;
		this.collection = collection;
		this.userItems = userItems;
	}

	@Override
	public void giveAway(UUID userId, UUID itemId, int quantity) {
		giveAway(userId, itemId, quantity, null);
	}

	@Override
	public void giveAway(UUID userId, UUID itemId, int quantity, String language) {
		UserItem current = userItems.find(userId, itemId).filter(UserItem::isInCollection).orElse(null);
		if (current == null) {
			return;
		}
		int left = current.getQuantity() - Math.max(quantity, 1);
		int had = language == null ? 0 : current.getLanguages().getOrDefault(language, 0);
		Map<String, Integer> languages = null;
		if (had > 0) {
			languages = new HashMap<>(current.getLanguages());
			languages.put(language, Math.max(0, had - Math.max(quantity, 1)));
		}
		UserItemRequest patch = left >= 1 ? request(null, left, null, null, null, null, languages)
				: request(false, null, null, null, null, null, null);
		collection.save(userId, itemId, patch, false, null);
	}

	@Override
	public void receive(UUID userId, UUID itemId, int quantity, Long unitPriceCents, String currency,
			LocalDate acquiredAt) {
		receive(userId, itemId, quantity, null, unitPriceCents, currency, acquiredAt);
	}

	@Override
	public void receive(UUID userId, UUID itemId, int quantity, String language, Long unitPriceCents, String currency,
			LocalDate acquiredAt) {
		int n = Math.max(quantity, 1);
		UserItem current = userItems.find(userId, itemId).orElse(null);
		boolean had = current != null && current.isInCollection();
		Map<String, Integer> languages = null;
		if (language != null) {
			languages = new HashMap<>(had ? current.getLanguages() : Map.of());
			languages.merge(language, n, Integer::sum);
		}
		UserItemRequest patch = had ? request(null, current.getQuantity() + n, false, null, null, null, languages)
				: request(true, n, false, unitPriceCents, unitPriceCents == null ? null : currency, acquiredAt, languages);
		collection.save(userId, itemId, patch, false, null);
	}

	@Override
	public boolean track(UUID userId, UUID itemId, String status) {
		UserItem current = userItems.find(userId, itemId).orElse(null);
		String now = current == null ? null : current.state().trackingStatus();
		List<String> states = states(itemId);
		String wanted = CollectionImportService.adaptStatus(status, states);
		if (wanted == null || wanted.equals(now)
				|| (now != null && !now.equals(CollectionImportService.adaptStatus("PLANNED", states))
						// Terminado y ahora con todo hecho: completado (ADR-316)
						&& !(TrackingStates.FINISHED.equals(now) && TrackingStates.COMPLETED.equals(wanted)))) {
			return false;
		}
		put(userId, itemId, wanted);
		return true;
	}

	private List<String> states(UUID itemId) {
		return items.find(itemId)
			.flatMap(i -> rules.activeHobby(i.hobbyId()))
			.map(h -> rules.trackingStates(h).stream().map(HobbyRules.TrackingState::code).toList())
			.orElse(List.of());
	}

	private void put(UUID userId, UUID itemId, String status) {
		UserItemRequest r = new UserItemRequest(null, false, null, status, null, null, null, null, null, null, null, null,
				null, null, null, null);
		collection.save(userId, itemId, collection.untilRelease(itemId, r), false, null);
	}

	@Override
	public void follow(UUID userId, Collection<Played> played, Duration idle) {
		Map<UUID, Played> byItem = new HashMap<>();
		// Dos ediciones de la otra plataforma pueden ser la misma ficha: cuenta la última que se usó
		played.forEach(p -> byItem.merge(p.itemId(), p,
				(a, b) -> new Played(a.itemId(), a.last().isAfter(b.last()) ? a.last() : b.last(), a.done() || b.done())));
		if (byItem.isEmpty()) {
			return;
		}
		Instant limit = clock.instant().minus(idle);
		Map<UUID, String> changes = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT item_id, tracking_status, status_since FROM user_items
				WHERE user_id = :u AND item_id IN (:items) AND tracking_status IS NOT NULL AND deleted_at IS NULL
				ORDER BY item_id
				""").param("u", userId).param("items", byItem.keySet()).query(rs -> {
			UUID item = rs.getObject("item_id", UUID.class);
			java.sql.Timestamp since = rs.getTimestamp("status_since");
			String next = following(rs.getString("tracking_status"), since == null ? Instant.EPOCH : since.toInstant(),
					byItem.get(item), limit);
			if (next != null) {
				changes.put(item, next);
			}
		});
		changes.forEach((item, next) -> {
			String status = CollectionImportService.adaptStatus(next, states(item));
			if (status != null) {
				put(userId, item, status);
			}
		});
	}

	/** El estado que le toca, o null si se queda como está. */
	static String following(String status, Instant since, Played p, Instant limit) {
		boolean used = p.last().isAfter(limit) && p.last().isAfter(since);
		return switch (TrackingStates.common(status)) {
			case TrackingStates.PLANNED, TrackingStates.ON_HOLD ->
				!used ? null : p.done() ? TrackingStates.COMPLETED : TrackingStates.IN_PROGRESS;
			case TrackingStates.IN_PROGRESS -> p.last().isAfter(limit) || since.isAfter(limit) ? null
					: p.done() ? TrackingStates.COMPLETED : TrackingStates.PLANNED;
			// Terminado y ahora con todo hecho: completado (ADR-316)
			case TrackingStates.FINISHED -> used && p.done() ? TrackingStates.COMPLETED : null;
			default -> null;
		};
	}

	@Override
	public String statusIn(UUID hobbyId, String status) {
		return rules.activeHobby(hobbyId)
			.map(h -> CollectionImportService.adaptStatus(status,
					rules.trackingStates(h).stream().map(HobbyRules.TrackingState::code).toList()))
			.orElse(null);
	}

	@Override
	public void brought(UUID userId, String hobbySlug) {
		if (rules.activeHobby(hobbySlug).isPresent()) {
			answers.answer(userId, hobbySlug, null);
		}
	}

	@Override
	public void fillDates(UUID userId, Collection<PlayedDates> dates) {
		for (PlayedDates d : dates) {
			jdbc.sql("""
					UPDATE user_items SET
					  started_at = coalesce(started_at, CASE WHEN :started::date <= coalesce(finished_at, :started::date) THEN :started::date END),
					  finished_at = CASE WHEN tracking_status IN ('COMPLETED', 'FINISHED') AND finished_at IS NULL
					                      AND :finished::date >= coalesce(started_at, :started::date, :finished::date)
					                     THEN :finished::date ELSE finished_at END,
					  version = version + 1, updated_at = now()
					WHERE user_id = :u AND item_id = :i AND deleted_at IS NULL
					  AND tracking_status IS NOT NULL AND tracking_status NOT IN (:planned)
					  AND (started_at IS NULL AND :started::date <= coalesce(finished_at, :started::date)
					       OR tracking_status IN ('COMPLETED', 'FINISHED') AND finished_at IS NULL
					          AND :finished::date >= coalesce(started_at, :started::date, :finished::date))
					""")
				.param("u", userId)
				.param("i", d.itemId())
				.param("started", d.started(), java.sql.Types.DATE)
				.param("finished", d.finished(), java.sql.Types.DATE)
				.param("planned", TrackingStates.codesOf(TrackingStates.PLANNED))
				.update();
		}
	}

	@Override
	public void achieved(UUID userId, Collection<Achieved> games) {
		for (Achieved a : games) {
			// Sin tocar updated_at: no es algo que haya hecho la persona aquí
			jdbc.sql("""
					UPDATE user_items SET progress = progress || jsonb_build_object(
					  'achievements', :n::int, 'achievementsTotal', :t::int, 'percent', :n::int * 100 / :t::int)
					WHERE user_id = :u AND item_id = :i AND deleted_at IS NULL
					  AND (progress ->> 'achievements', progress ->> 'achievementsTotal')
					      IS DISTINCT FROM (:n::int::text, :t::int::text)
					""")
				.param("n", a.unlocked())
				.param("t", a.total())
				.param("u", userId)
				.param("i", a.itemId())
				.update();
		}
	}

	@Override
	@Transactional(readOnly = true)
	public Set<UUID> bare(UUID userId, Collection<UUID> itemIds) {
		if (itemIds.isEmpty()) {
			return Set.of();
		}
		return new HashSet<>(jdbc.sql("""
				SELECT item_id FROM user_items
				WHERE user_id = :u AND item_id IN (:items) AND in_collection AND deleted_at IS NULL
				  AND quantity = 1 AND condition IS NULL AND purchase_price_cents IS NULL
				  -- La fecha se pone sola al darlo de alta: solo cuenta la que se escribió
				  AND (acquired_at IS NULL OR abs(acquired_at - created_at::date) <= 1)
				  AND edition_id IS NULL AND NOT for_trade AND NOT for_sale
				  AND location IS NULL
				  AND NOT EXISTS (SELECT 1 FROM item_copies c WHERE c.user_id = user_items.user_id AND c.item_id = user_items.item_id)
				  AND languages = '{}'::jsonb AND custom_attributes = '{}'::jsonb
				""").param("u", userId).param("items", itemIds).query(UUID.class).list());
	}

	@Override
	public void takeOut(UUID userId, UUID itemId) {
		collection.save(userId, itemId, request(false, null, null, null, null, null, null), false, null);
	}

	private static UserItemRequest request(Boolean inCollection, Integer quantity, Boolean inWishlist, Long price,
			String currency, LocalDate acquiredAt, Map<String, Integer> languages) {
		return new UserItemRequest(inCollection, inWishlist, null, null, null, quantity, null, acquiredAt, price,
				currency, null, null, null, null, null, null, null, null, null, languages);
	}

}
