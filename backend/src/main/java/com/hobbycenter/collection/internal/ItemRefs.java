package com.hobbycenter.collection.internal;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.i18n.I18n;

/** Construye las referencias a items (título resuelto, tipo, portada) a partir de Content. */
@Component
class ItemRefs {

	private final ItemCatalog items;

	private final HobbyCatalog catalog;

	ItemRefs(ItemCatalog items, HobbyCatalog catalog) {
		this.items = items;
		this.catalog = catalog;
	}

	Map<UUID, ItemSummary> summaries(Collection<UUID> ids) {
		return items.find(ids);
	}

	CollectionItemRef ref(ItemSummary item) {
		Optional<ContentTypeSummary> type = catalog.contentType(item.contentTypeId());
		String localized = I18n.resolve(item.titleI18n());
		return new CollectionItemRef(item.id(), localized != null ? localized : item.title(),
				type.map(ContentTypeSummary::hobbySlug).orElse(""), type.map(ContentTypeSummary::code).orElse(""),
				type.map(t -> I18n.resolve(t.name())).orElse(null), type.map(ContentTypeSummary::icon).orElse(null),
				FileCatalog.thumbUrl(item.coverFileId()), item.releaseDate(),
				type.filter(t -> t.setGrouping() != null).map(t -> items.distinction(item)).orElse(null),
				items.market(item));
	}

	/** Título para ordenar y para el CSV. */
	static String title(ItemSummary item) {
		String localized = I18n.resolve(item.titleI18n());
		return localized != null ? localized : item.title();
	}

}
