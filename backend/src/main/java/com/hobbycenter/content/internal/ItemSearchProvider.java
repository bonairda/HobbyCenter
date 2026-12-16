package com.hobbycenter.content.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.shared.search.SearchProvider;

/** Items publicados (búsqueda por título con trigramas). */
@Component
class ItemSearchProvider implements SearchProvider {

	private final ItemService items;

	ItemSearchProvider(ItemService items) {
		this.items = items;
	}

	@Override
	public String type() {
		return "ITEM";
	}

	@Override
	public List<SearchHit> search(String query, UUID viewer, int limit) {
		return items.autocomplete(query, null, null, limit)
			.stream()
			.map((s) -> new SearchHit(s.id().toString(), s.title(), s.contentTypeName(), s.coverUrl(), "category",
					"/h/" + s.hobby() + "/items/" + s.id()))
			.toList();
	}

}
