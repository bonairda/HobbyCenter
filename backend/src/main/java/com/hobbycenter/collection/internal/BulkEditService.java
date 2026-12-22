package com.hobbycenter.collection.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.hobbycenter.collection.internal.CollectionDtos.UserItemRequest;
import com.hobbycenter.shared.web.ApiException;

/**
 * Edición en bloque de la colección (ADR-105): la misma acción sobre varios items a la vez. Cada
 * item se guarda por separado (con las mismas reglas que uno a uno) y los fallos se devuelven con su
 * item, sin deshacer los que sí se guardaron.
 */
@Service
class BulkEditService {

	static final int MAX_ITEMS = 500;

	enum Action {

		/** Estado de seguimiento ({@code trackingStatus}; vacío lo quita). */
		STATUS,
		/** Añadir a una de mis listas ({@code listId}). */
		ADD_TO_LIST,
		/** PUBLIC o PRIVATE ({@code visibility}). */
		VISIBILITY,
		/** Marcar o desmarcar «Para intercambiar» ({@code forTrade}). */
		FOR_TRADE,
		/** Llevar o dejar de llevar a vender ({@code forSale}, ADR-232). */
		FOR_SALE,
		/** Un dato propio, p. ej. el número de serie ({@code attributeName}, {@code attributeValue}; vacío lo quita). */
		ATTRIBUTE,
		/** Idioma de todas las copias de cada carta ({@code language}; vacío lo quita, ADR-189). */
		LANGUAGE,
		/** Dónde se guarda ({@code location}; vacío lo quita, ADR-249). */
		LOCATION,
		/** Quitar de la colección (se conserva la wishlist y el seguimiento). */
		REMOVE_FROM_COLLECTION,
		/** Quitar de la wishlist. */
		REMOVE_FROM_WISHLIST,
		/** Quitar del todo. */
		REMOVE

	}

	record Request(List<UUID> itemIds, Action action, String trackingStatus, UUID listId, String visibility,
			Boolean forTrade, String attributeName, String attributeValue, String language, Boolean forSale, String location) {
	}

	record Failure(UUID itemId, String error) {
	}

	record Outcome(int done, List<Failure> failures) {
	}

	private final CollectionService collection;

	private final ListService lists;

	private final UserItemRepository userItems;

	BulkEditService(CollectionService collection, ListService lists, UserItemRepository userItems) {
		this.collection = collection;
		this.lists = lists;
		this.userItems = userItems;
	}

	Outcome apply(UUID userId, Request r) {
		if (r.action() == null) {
			throw ApiException.badRequest("validation", "action: required");
		}
		if (r.itemIds() == null || r.itemIds().isEmpty()) {
			throw ApiException.badRequest("validation", "itemIds: at least one");
		}
		List<UUID> ids = new ArrayList<>(new LinkedHashSet<>(r.itemIds()));
		if (ids.size() > MAX_ITEMS) {
			throw ApiException.badRequest("validation", "itemIds: up to " + MAX_ITEMS);
		}
		validate(r);
		int done = 0;
		List<Failure> failures = new ArrayList<>();
		for (UUID itemId : ids) {
			try {
				one(userId, itemId, r);
				done++;
			}
			catch (ApiException ex) {
				failures.add(new Failure(itemId, ex.type()));
			}
		}
		return new Outcome(done, failures);
	}

	private static void validate(Request r) {
		switch (r.action()) {
			case ADD_TO_LIST -> {
				if (r.listId() == null) {
					throw ApiException.badRequest("validation", "listId: required");
				}
			}
			case VISIBILITY -> {
				if (!"PUBLIC".equals(r.visibility()) && !"PRIVATE".equals(r.visibility())) {
					throw ApiException.badRequest("validation", "visibility: PUBLIC or PRIVATE");
				}
			}
			case FOR_TRADE -> {
				if (r.forTrade() == null) {
					throw ApiException.badRequest("validation", "forTrade: required");
				}
			}
			case FOR_SALE -> {
				if (r.forSale() == null) {
					throw ApiException.badRequest("validation", "forSale: required");
				}
			}
			case ATTRIBUTE -> {
				if (r.attributeName() == null || r.attributeName().isBlank() || r.attributeName().length() > 60) {
					throw ApiException.badRequest("validation", "attributeName: 1-60 characters");
				}
				if (r.attributeValue() != null && r.attributeValue().length() > 500) {
					throw ApiException.badRequest("validation", "attributeValue: up to 500 characters");
				}
			}
			default -> {
				// sin datos extra
			}
		}
	}

	private void one(UUID userId, UUID itemId, Request r) {
		UserItem current = userItems.find(userId, itemId).orElseThrow(() -> ApiException.notFound("Item"));
		switch (r.action()) {
			case STATUS -> patch(userId, itemId, new UserItemRequest(null, null, null,
					r.trackingStatus() == null ? "" : r.trackingStatus(), null, null, null, null, null, null, null, null,
					null, null, null, null));
			case ADD_TO_LIST -> lists.addItem(userId, r.listId(), itemId, null);
			case VISIBILITY -> patch(userId, itemId, new UserItemRequest(null, null, null, null, null, null, null, null,
					null, null, null, null, null, UserItem.Visibility.valueOf(r.visibility()), null, null));
			case FOR_TRADE -> {
				if (r.forTrade() && !current.isInCollection()) {
					throw ApiException.unprocessable("not-in-collection", "Only items in the collection can be traded");
				}
				patch(userId, itemId, new UserItemRequest(null, null, null, null, null, null, null, null, null, null,
						null, null, null, null, null, null, null, null, r.forTrade()));
			}
			case FOR_SALE -> {
				if (r.forSale() && !current.isInCollection()) {
					throw ApiException.unprocessable("not-in-collection", "Only items in the collection can be sold");
				}
				current.setForSale(r.forSale());
				userItems.save(current);
			}
			case ATTRIBUTE -> {
				Map<String, Object> attrs = new LinkedHashMap<>(current.getCustomAttributes());
				String name = r.attributeName().strip();
				if (r.attributeValue() == null || r.attributeValue().isBlank()) {
					attrs.remove(name);
				}
				else {
					attrs.put(name, r.attributeValue().strip());
				}
				patch(userId, itemId, new UserItemRequest(null, null, null, null, null, null, null, null, null, null,
						null, null, attrs, null, null, null));
			}
			case LANGUAGE -> {
				if (!collection.hasLanguages(current)) {
					throw ApiException.unprocessable("no-language", "Only cards in the collection have a language");
				}
				patch(userId, itemId, new UserItemRequest(null, null, null, null, null, null, null, null, null, null, null,
						null, null, null, null, null, null, null, null, r.language() == null || r.language().isBlank()
								? Map.of() : Map.of(r.language(), current.getQuantity())));
			}
			case LOCATION -> {
				if (!current.isInCollection()) {
					throw ApiException.unprocessable("not-in-collection", "Only items in the collection have a location");
				}
				patch(userId, itemId, new UserItemRequest(null, null, null, null, null, null, null, null, null, null, null,
						null, null, null, null, null, null, null, null, null, r.location() == null ? "" : r.location()));
			}
			case REMOVE_FROM_COLLECTION -> patch(userId, itemId, new UserItemRequest(false, null, null, null, null, null,
					null, null, null, null, null, null, null, null, null, null));
			case REMOVE_FROM_WISHLIST -> patch(userId, itemId, new UserItemRequest(null, false, null, null, null, null,
					null, null, null, null, null, null, null, null, null, null));
			case REMOVE -> collection.remove(userId, itemId);
		}
	}

	private void patch(UUID userId, UUID itemId, UserItemRequest r) {
		collection.saveByHand(userId, itemId, r, false, null);
	}

}
