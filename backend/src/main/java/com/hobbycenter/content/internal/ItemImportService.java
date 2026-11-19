package com.hobbycenter.content.internal;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.hobbycenter.content.ItemImporter;
import com.hobbycenter.shared.web.ApiException;

/** Implementación de {@link ItemImporter}: delega en {@link ItemService}. */
@Service
class ItemImportService implements ItemImporter {

	private final ItemService service;

	ItemImportService(ItemService service) {
		this.service = service;
	}

	@Override
	public ImportResult upsert(ImportedItem item) {
		return service.importItem(item);
	}

	@Override
	public void relate(UUID sourceItemId, UUID targetItemId, String relationType) {
		ItemRelation.Type type;
		try {
			type = ItemRelation.Type.valueOf(relationType);
		}
		catch (IllegalArgumentException ex) {
			throw ApiException.badRequest("validation", "Unknown relation type: " + relationType);
		}
		service.relateImported(sourceItemId, targetItemId, type);
	}

	@Override
	public boolean exists(UUID itemId) {
		return service.exists(itemId);
	}

}
