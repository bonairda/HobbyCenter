package com.hobbycenter.news.internal;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.news.NewsCatalog;

@Service
@Transactional(readOnly = true)
class NewsCatalogService implements NewsCatalog {

	private final NewsService service;

	NewsCatalogService(NewsService service) {
		this.service = service;
	}

	@Override
	public List<NewsEntry> latest(Collection<UUID> hobbyIds, String section, int limit) {
		return service.latest(hobbyIds, section, limit)
			.stream()
			.map(r -> new NewsEntry(r.id(), r.title(), r.url(), r.imageUrl(), r.source(), r.hobbyId(), r.publishedAt()))
			.toList();
	}

}
