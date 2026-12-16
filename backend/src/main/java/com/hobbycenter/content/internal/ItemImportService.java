package com.hobbycenter.content.internal;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.content.ItemImporter;
import com.hobbycenter.shared.web.ApiException;

/** Implementación de {@link ItemImporter}: delega en {@link ItemService}. */
@Service
class ItemImportService implements ItemImporter {

	private final ItemService service;

	private final JdbcClient jdbc;

	ItemImportService(ItemService service, JdbcClient jdbc) {
		this.service = service;
		this.jdbc = jdbc;
	}

	@Override
	@Transactional
	public void rankByPopularity(List<UUID> itemIds) {
		if (itemIds.isEmpty()) {
			return;
		}
		// En orden de id y en una sola sentencia: sin tocar updated_at ni la versión del item
		jdbc.sql("""
				UPDATE items i SET popularity_rank = r.n
				FROM unnest(CAST(string_to_array(:ids, ',') AS uuid[])) WITH ORDINALITY AS r(id, n)
				WHERE i.id = r.id AND i.popularity_rank IS DISTINCT FROM r.n
				""").param("ids", itemIds.stream().distinct().map(UUID::toString).collect(Collectors.joining(","))).update();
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
