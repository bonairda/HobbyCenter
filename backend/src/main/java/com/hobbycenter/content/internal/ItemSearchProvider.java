package com.hobbycenter.content.internal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;

import com.hobbycenter.shared.search.SearchProvider;

/** Items publicados (búsqueda por título con trigramas). */
@Component
class ItemSearchProvider implements SearchProvider {

	private final ItemService items;

	private final HobbyCatalog catalog;

	ItemSearchProvider(ItemService items, HobbyCatalog catalog) {
		this.items = items;
		this.catalog = catalog;
	}

	@Override
	public String type() {
		return "ITEM";
	}

	@Override
	public List<SearchHit> search(String query, UUID viewer, int limit) {
		return search(query, null, viewer, limit);
	}

	@Override
	public List<SearchHit> search(String query, String hobby, UUID viewer, int limit) {
		// El icono de su tipo (mando, claqueta, libro…) y el año: con el mismo título, el juego y el
		// anime se distinguen de un vistazo (ADR-160)
		Map<String, String> icons = new HashMap<>();
		catalog.publicContentTypes()
			.forEach(t -> icons.put(t.hobbySlug() + "/" + t.code(), t.icon() == null ? "category" : t.icon()));
		return items.autocomplete(query, hobby, null, limit)
			.stream()
			.map((s) -> new SearchHit(s.id().toString(), s.title(),
					s.detail() == null || s.contentTypeName() == null ? s.contentTypeName()
							: s.contentTypeName() + " · " + s.detail(),
					s.coverUrl(), icons.getOrDefault(s.hobby() + "/" + s.contentType(), "category"),
					"/h/" + s.hobby() + "/items/" + s.id()))
			.toList();
	}

}
