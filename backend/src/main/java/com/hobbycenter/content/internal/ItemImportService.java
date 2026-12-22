package com.hobbycenter.content.internal;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.content.ItemImporter;
import com.hobbycenter.shared.Ids;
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
	@Transactional
	public ImportResult upsert(ImportedItem item) {
		ImportResult result = service.importItem(item);
		addCodes(result.itemId(), item.codes());
		addEditions(result.itemId(), item.editions());
		return result;
	}

	private void addCodes(UUID itemId, List<String> codes) {
		List<String> valid = codes == null ? List.of()
				: codes.stream().filter(c -> c != null && c.matches("\\d{8,14}")).distinct().toList();
		if (valid.isEmpty()) {
			return;
		}
		jdbc.sql("""
				INSERT INTO item_codes (code, item_id, created_at)
				SELECT c, :item, now() FROM unnest(string_to_array(:codes, ',')) AS c
				ON CONFLICT (code, item_id) DO NOTHING
				""").param("item", itemId).param("codes", String.join(",", valid)).update();
	}

	/** Una edición borrada a mano no vuelve: se mira también entre las borradas. */
	private void addEditions(UUID itemId, List<ImportedEdition> editions) {
		for (ImportedEdition e : editions == null ? List.<ImportedEdition>of() : editions) {
			jdbc.sql("""
					INSERT INTO item_editions (id, item_id, label, year, language, format, finish, code, created_at)
					SELECT :id, :item, :label, CAST(:year AS smallint), :language, :format, :finish, :code, now()
					WHERE NOT EXISTS (SELECT 1 FROM item_editions WHERE item_id = :item AND lower(label) = lower(:label))
					""")
				.param("id", Ids.newId())
				.param("item", itemId)
				.param("label", e.label())
				.param("year", e.year(), java.sql.Types.SMALLINT)
				.param("language", e.language(), java.sql.Types.VARCHAR)
				.param("format", e.format(), java.sql.Types.VARCHAR)
				.param("finish", e.finish(), java.sql.Types.VARCHAR)
				.param("code", e.code(), java.sql.Types.VARCHAR)
				.update();
		}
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
