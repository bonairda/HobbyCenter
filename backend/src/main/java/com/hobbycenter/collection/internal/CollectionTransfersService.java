package com.hobbycenter.collection.internal;

import java.time.LocalDate;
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
		UserItem current = userItems.find(userId, itemId).filter(UserItem::isInCollection).orElse(null);
		if (current == null) {
			return;
		}
		int left = current.getQuantity() - Math.max(quantity, 1);
		UserItemRequest patch = left >= 1 ? request(null, left, null, null, null, null)
				: request(false, null, null, null, null, null);
		collection.save(userId, itemId, patch, false, null);
	}

	@Override
	public void receive(UUID userId, UUID itemId, int quantity, Long unitPriceCents, String currency,
			LocalDate acquiredAt) {
		int n = Math.max(quantity, 1);
		UserItem current = userItems.find(userId, itemId).orElse(null);
		UserItemRequest patch = current != null && current.isInCollection()
				? request(null, current.getQuantity() + n, false, null, null, null)
				: request(true, n, false, unitPriceCents, unitPriceCents == null ? null : currency, acquiredAt);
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
			String currency, LocalDate acquiredAt) {
		return new UserItemRequest(inCollection, inWishlist, null, null, null, quantity, null, acquiredAt, price,
				currency, null, null, null, null, null, null);
	}

}
