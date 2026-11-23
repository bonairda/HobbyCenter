package com.hobbycenter.collection.internal;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionTransfers;
import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;

@Service
@Transactional
class CollectionTransfersService implements CollectionTransfers {

	private final CollectionService collection;

	private final UserItemRepository userItems;

	CollectionTransfersService(CollectionService collection, UserItemRepository userItems) {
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

	private static UserItemRequest request(Boolean inCollection, Integer quantity, Boolean inWishlist, Long price,
			String currency, LocalDate acquiredAt) {
		return new UserItemRequest(inCollection, inWishlist, null, null, null, quantity, null, acquiredAt, price,
				currency, null, null, null, null, null, null);
	}

}
