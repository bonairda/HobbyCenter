package com.hobbycenter.collection.internal;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.configuration.AttributeDef;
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

	/**
	 * Lo que tiene un item en cada atributo por el que filtra el catálogo, para filtrar igual dentro de una
	 * expansión o una lista (ADR-348). El dinero, en céntimos.
	 */
	Map<String, List<String>> facts(ItemSummary item) {
		Map<String, List<String>> out = new LinkedHashMap<>();
		if (item.attributes() == null) {
			return out;
		}
		catalog.publishedSchema(item.contentTypeId()).ifPresent(schema -> {
			for (AttributeDef def : schema.attributes()) {
				if (def.filterable()) {
					List<String> values = values(item.attributes().get(def.key()));
					if (!values.isEmpty()) {
						out.put(def.key(), values);
					}
				}
			}
		});
		return out;
	}

	/** El nombre de la opción que tiene en ese atributo; null si no tiene. */
	String label(ItemSummary item, String attribute) {
		Object value = item.attributes() == null ? null : item.attributes().get(attribute);
		if (value == null) {
			return null;
		}
		return catalog.publishedSchema(item.contentTypeId())
			.stream()
			.flatMap(schema -> schema.attributes().stream())
			.filter(def -> def.key().equals(attribute) && def.options() != null)
			.flatMap(def -> def.options().stream())
			.filter(o -> o.value().equals(value))
			.map(o -> I18n.resolve(o.label()))
			.findFirst()
			.orElse(null);
	}

	private static List<String> values(Object raw) {
		return switch (raw) {
			case null -> List.of();
			case Collection<?> many -> many.stream().filter(java.util.Objects::nonNull).map(String::valueOf).toList();
			case Map<?, ?> money -> money.get("amount") == null ? List.of() : List.of(String.valueOf(money.get("amount")));
			default -> String.valueOf(raw).isBlank() ? List.of() : List.of(String.valueOf(raw));
		};
	}

	/** Título para ordenar y para el CSV. */
	static String title(ItemSummary item) {
		String localized = I18n.resolve(item.titleI18n());
		return localized != null ? localized : item.title();
	}

}
