package com.hobbycenter.shops.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.search.SearchProvider;

/** Tiendas activas por nombre o ciudad. */
@Component
class ShopSearchProvider implements SearchProvider {

	private final ShopInsights insights;

	ShopSearchProvider(ShopInsights insights) {
		this.insights = insights;
	}

	@Override
	public String type() {
		return "SHOP";
	}

	@Override
	public List<SearchHit> search(String query, UUID viewer, int limit) {
		return insights.directory(null, null, query, limit)
			.stream()
			.map(ShopInsights.Listed::entry)
			.map((s) -> new SearchHit(s.slug(), s.name(), s.city(), FileCatalog.thumbUrl(s.logoFileId()), "storefront",
					"/s/" + s.slug()))
			.toList();
	}

}
