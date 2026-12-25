package com.hobbycenter.messaging.internal;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.i18n.I18n;

/**
 * Los items que se envían en un mensaje (ADR-313), tal como están ahora en el catálogo. Los que ya
 * no están publicados no aparecen; uno fusionado se cambia por el que lo sustituye.
 */
@Component
class MessageItems {

	record MessageItem(UUID id, String hobby, String title, Integer year, String coverUrl) {
	}

	private final ItemCatalog catalog;

	private final HobbyCatalog hobbies;

	MessageItems(ItemCatalog catalog, HobbyCatalog hobbies) {
		this.catalog = catalog;
		this.hobbies = hobbies;
	}

	Map<UUID, MessageItem> find(Collection<UUID> ids) {
		if (ids.isEmpty()) {
			return Map.of();
		}
		Map<UUID, ItemSummary> items = new HashMap<>(catalog.find(ids));
		List<UUID> merged = items.values().stream().map(ItemSummary::mergedIntoId).filter(java.util.Objects::nonNull).toList();
		Map<UUID, ItemSummary> targets = merged.isEmpty() ? Map.of() : catalog.find(merged);
		Map<UUID, String> slugs = hobbies.hobbySlugs();
		Map<UUID, MessageItem> found = new HashMap<>();
		items.forEach((id, item) -> {
			ItemSummary now = item.mergedIntoId() == null ? item : targets.get(item.mergedIntoId());
			if (now != null && now.published() && slugs.containsKey(now.hobbyId())) {
				String localized = I18n.resolve(now.titleI18n());
				found.put(id, new MessageItem(now.id(), slugs.get(now.hobbyId()),
						localized == null || localized.isBlank() ? now.title() : localized,
						now.releaseDate() == null ? null : now.releaseDate().getYear(),
						FileCatalog.thumbUrl(now.coverFileId())));
			}
		});
		return found;
	}

}
