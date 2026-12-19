package com.hobbycenter.content.internal;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.internal.ItemDtos.ItemCardView;
import com.hobbycenter.content.internal.ItemDtos.ItemCategoryRef;
import com.hobbycenter.content.internal.ItemDtos.ItemDetailView;
import com.hobbycenter.content.internal.ItemDtos.ItemImageView;
import com.hobbycenter.content.internal.ItemDtos.ItemRelationView;
import com.hobbycenter.content.internal.ItemDtos.ItemSuggestionView;
import com.hobbycenter.content.internal.ItemDtos.ItemTagRef;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.shared.i18n.I18n;

/** Traduce items a vistas de la API con los textos resueltos al idioma pedido. */
@Component
class ItemViews {

	private final HobbyCatalog catalog;

	private final MarketPrices prices;

	ItemViews(HobbyCatalog catalog, MarketPrices prices) {
		this.catalog = catalog;
		this.prices = prices;
	}

	static String title(Item item) {
		String localized = I18n.resolve(item.getTitleI18n());
		return localized != null ? localized : item.getTitle();
	}

	private Optional<ContentTypeSummary> type(Item item) {
		return catalog.contentType(item.getContentTypeId());
	}

	ItemCardView card(Item item) {
		Optional<ContentTypeSummary> type = type(item);
		boolean reviews = reviewsEnabled(item.getHobbyId());
		return new ItemCardView(item.getId(), item.getSlug(), title(item),
				type.map(ContentTypeSummary::hobbySlug).orElse(""), type.map(ContentTypeSummary::code).orElse(""),
				type.map(t -> I18n.resolve(t.name())).orElse(null), type.map(ContentTypeSummary::icon).orElse(null),
				FileCatalog.thumbUrl(item.getCoverFileId()), item.getReleaseDate(), item.getStatus().name(),
				item.getAttributes(), item.getCreatedAt(), reviews ? item.getRatingAvg() : null,
				reviews ? item.getRatingCount() : 0,
				type.map(ContentTypeSummary::setGrouping).map(g -> edition(item.getAttributes(), g)).orElse(null),
				prices.of(item.getContentTypeId(), item.getTitle(), item.getAttributes()));
	}

	/** Módulo de reseñas: si el hobby lo tiene apagado, la nota media no se enseña. */
	static final String REVIEWS = "REVIEWS";

	/** {@code activeHobbies} va en la caché de configuración: no consulta la base de datos por cada tarjeta. */
	boolean reviewsEnabled(UUID hobbyId) {
		return catalog.activeHobbies().stream().anyMatch(h -> h.id().equals(hobbyId) && h.moduleEnabled(REVIEWS));
	}

	ItemSuggestionView suggestion(Item item) {
		Optional<ContentTypeSummary> type = type(item);
		return new ItemSuggestionView(item.getId(), title(item), type.map(ContentTypeSummary::hobbySlug).orElse(""),
				type.map(ContentTypeSummary::code).orElse(""), type.map(t -> I18n.resolve(t.name())).orElse(null),
				FileCatalog.thumbUrl(item.getCoverFileId()),
				distinction(item.getReleaseDate(), item.getAttributes(),
						type.map(ContentTypeSummary::setGrouping).orElse(null)));
	}

	/** Lo que distingue a dos con el mismo título (ADR-148): edición y número de una carta, y el año. */
	static String distinction(java.time.LocalDate released, Map<String, Object> attributes, HobbyCatalog.SetGrouping g) {
		java.util.StringJoiner out = new java.util.StringJoiner(" · ");
		String edition = g == null ? null : edition(attributes, g);
		if (edition != null) {
			out.add(edition);
		}
		Object year = released != null ? (Object) released.getYear() : attributes.get("year");
		if (year != null) {
			out.add(year.toString());
		}
		return out.length() == 0 ? null : out.toString();
	}

	/** «Surging Sparks #136»; null si no se sabe la edición. */
	static String edition(Map<String, Object> attributes, HobbyCatalog.SetGrouping g) {
		if (!(attributes.get(g.name()) instanceof String set) || set.isBlank()) {
			return null;
		}
		Object number = g.number() == null ? null : attributes.get(g.number());
		return number == null ? set : set + " #" + number;
	}

	/** Mantiene el orden de {@code ids} (el de la búsqueda). */
	<T> List<T> inOrder(List<UUID> ids, Collection<Item> items, Function<Item, T> mapper) {
		Map<UUID, Item> byId = items.stream().collect(Collectors.toMap(Item::getId, Function.identity()));
		return ids.stream().map(byId::get).filter(java.util.Objects::nonNull).map(mapper).toList();
	}

	ItemDetailView detail(Item item, List<ItemRelationView> relations, boolean canEdit, boolean canModerate) {
		Optional<ContentTypeSummary> type = type(item);
		Map<UUID, HobbyCatalog.CategorySummary> categories = catalog.categories(item.getHobbyId())
			.stream()
			.collect(Collectors.toMap(HobbyCatalog.CategorySummary::id, Function.identity()));
		Map<UUID, HobbyCatalog.TagSummary> tags = catalog.tags(item.getHobbyId())
			.stream()
			.collect(Collectors.toMap(HobbyCatalog.TagSummary::id, Function.identity()));
		List<ItemCategoryRef> categoryRefs = item.getCategoryIds()
			.stream()
			.map(categories::get)
			.filter(java.util.Objects::nonNull)
			.map(c -> new ItemCategoryRef(c.id(), c.slug(), I18n.resolve(c.name())))
			.toList();
		List<ItemTagRef> tagRefs = item.getTagIds()
			.stream()
			.map(tags::get)
			.filter(java.util.Objects::nonNull)
			.map(t -> new ItemTagRef(t.slug(), I18n.resolve(t.name())))
			.toList();
		List<ItemImageView> images = item.getImages()
			.stream()
			.map(i -> new ItemImageView(i.getFileId(), FileCatalog.url(i.getFileId()), i.getKind().name()))
			.toList();
		return new ItemDetailView(item.getId(), item.getSlug(), title(item), item.getTitle(), item.getTitleI18n(),
				item.getDescription(), item.getDescriptionI18n(), type.map(ContentTypeSummary::hobbySlug).orElse(""),
				type.map(ContentTypeSummary::code).orElse(""), type.map(t -> I18n.resolve(t.name())).orElse(null),
				type.map(ContentTypeSummary::icon).orElse(null), item.getSchemaVersion(), item.getAttributes(),
				item.getReleaseDate(), item.getCoverFileId(), FileCatalog.url(item.getCoverFileId()), images,
				categoryRefs, tagRefs, relations, item.getStatus().name(), item.getOrigin().name(),
				item.getMergedIntoId(), item.getReviewNote(), item.getCreatedBy(), item.getCreatedAt(),
				item.getUpdatedAt(), item.getVersion(), canEdit, canModerate,
				prices.of(item.getContentTypeId(), item.getTitle(), item.getAttributes()));
	}

}
