package com.hobbycenter.collection.internal;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionTransfers;
import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;
import com.hobbycenter.content.ItemCatalog;

@Service
@Transactional
class CollectionTransfersService implements CollectionTransfers {

	private final CollectionService collection;

	private final UserItemRepository userItems;

	private final ItemCatalog items;

	private final HobbyRules rules;

	CollectionTransfersService(CollectionService collection, UserItemRepository userItems, ItemCatalog items,
			HobbyRules rules) {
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
	public boolean addOwned(UUID userId, UUID itemId, String status) {
		UserItem current = userItems.find(userId, itemId).orElse(null);
		if (current != null && current.isInCollection()) {
			return false;
		}
		String state = null;
		if (status != null && (current == null || current.state().trackingStatus() == null)) {
			state = items.find(itemId)
				.flatMap(i -> rules.activeHobby(i.hobbyId()))
				.map(h -> CollectionImportService.adaptStatus(status,
						rules.trackingStates(h).stream().map(HobbyRules.TrackingState::code).toList()))
				.orElse(null);
		}
		UserItemRequest owned = new UserItemRequest(true, false, null, state, null, null, null, null, null, null, null, null,
				null, null, null, null);
		collection.save(userId, itemId, collection.untilRelease(itemId, owned), false, null);
		return true;
	}

	private static UserItemRequest request(Boolean inCollection, Integer quantity, Boolean inWishlist, Long price,
			String currency, LocalDate acquiredAt, Map<String, Integer> languages) {
		return new UserItemRequest(inCollection, inWishlist, null, null, null, quantity, null, acquiredAt, price,
				currency, null, null, null, null, null, null, null, null, null, languages);
	}

}
