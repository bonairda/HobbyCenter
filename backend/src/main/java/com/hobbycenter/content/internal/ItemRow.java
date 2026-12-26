package com.hobbycenter.content.internal;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import com.hobbycenter.content.ItemCatalog.ItemSummary;

/** Las columnas de un item que hacen falta para {@link ItemSummary}. */
record ItemRow(UUID id, UUID hobbyId, UUID contentTypeId, String title, Map<String, String> titleI18n, String slug,
		UUID coverFileId, LocalDate releaseDate, Map<String, Object> attributes, Item.Status status, UUID mergedIntoId) {

	ItemSummary summary() {
		return new ItemSummary(id, hobbyId, contentTypeId, title, Map.copyOf(titleI18n), slug, coverFileId, releaseDate,
				attributes, status.name(), mergedIntoId);
	}

}
