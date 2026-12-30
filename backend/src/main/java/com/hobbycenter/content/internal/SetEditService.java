package com.hobbycenter.content.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.SetEdits;
import com.hobbycenter.shared.web.ApiException;

/** Solo se guarda lo que se aparta de la fuente: {@code set_edits} (ADR-379). */
@Service
@Transactional
class SetEditService implements SetEdits {

	private final JdbcClient jdbc;

	private final CardSets cards;

	private final ItemCatalog catalog;

	SetEditService(JdbcClient jdbc, CardSets cards, ItemCatalog catalog) {
		this.jdbc = jdbc;
		this.cards = cards;
		this.catalog = catalog;
	}

	@Override
	public int edit(SetScope set, Collection<UUID> itemIds, boolean included, UUID by) {
		Set<UUID> ids = new LinkedHashSet<>(itemIds);
		if (ids.isEmpty()) {
			return 0;
		}
		if (included) {
			requireSameKind(set, ids);
		}
		Set<UUID> own = set.isSeries() ? ownOfSeries(set.scopeId(), ids) : cards.own(set.scopeId(), set.value(), ids);
		int changed = 0;
		for (UUID id : ids) {
			// Lo que trae la fuente solo se apunta si se quita; lo demás, solo si se añade
			changed += own.contains(id) == included ? forget(set, id) : note(set, id, included, by);
		}
		if (!included && (set.isSeries() ? catalog.seriesMembers(List.of(set.scopeId())).isEmpty()
				: cards.set(set.scopeId(), set.value()).filter(s -> s.value().equals(set.value())).isEmpty())) {
			throw ApiException.unprocessable("set-empty", "A set needs at least one of its own items");
		}
		cards.forget();
		return changed;
	}

	private int note(SetScope set, UUID itemId, boolean included, UUID by) {
		return jdbc.sql("""
				INSERT INTO set_edits (scope_id, set_value, item_id, included, edited_by)
				VALUES (:scope, :value, :item, :included, :by) ON CONFLICT (scope_id, set_value, item_id)
				DO UPDATE SET included = excluded.included, edited_by = excluded.edited_by, edited_at = now()
				WHERE set_edits.included <> excluded.included
				""")
			.param("scope", set.scopeId())
			.param("value", set.value())
			.param("item", itemId)
			.param("included", included)
			.param("by", by)
			.update();
	}

	private int forget(SetScope set, UUID itemId) {
		return jdbc.sql("DELETE FROM set_edits WHERE scope_id = :scope AND set_value = :value AND item_id = :item")
			.param("scope", set.scopeId())
			.param("value", set.value())
			.param("item", itemId)
			.update();
	}

	/** En una expansión, solo cartas de su juego; en una serie, solo cosas de su hobby. */
	private void requireSameKind(SetScope set, Set<UUID> ids) {
		long fit = set.isSeries() ? jdbc.sql("""
				SELECT count(*) FROM items i JOIN items s ON s.id = :scope AND s.hobby_id = i.hobby_id
				WHERE i.id IN (:ids) AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL
				""").param("scope", set.scopeId()).param("ids", ids).query(Long.class).single()
				: cards.sameGroup(set.scopeId(), set.value(), ids);
		if (fit != ids.size()) {
			throw ApiException.badRequest("validation", "itemIds: published items of the same game or hobby only");
		}
	}

	private Set<UUID> ownOfSeries(UUID seriesId, Set<UUID> ids) {
		return new HashSet<>(jdbc.sql("""
				SELECT source_item_id FROM item_relations
				WHERE relation_type IN ('PART_OF', 'EXPANSION_OF') AND target_item_id = :series AND source_item_id IN (:ids)
				UNION
				SELECT target_item_id FROM item_relations
				WHERE relation_type = 'CONTAINS' AND source_item_id = :series AND target_item_id IN (:ids)
				UNION
				SELECT target_item_id FROM item_relations
				WHERE relation_type = 'EXPANSION_OF' AND target_item_id = :series AND target_item_id IN (:ids)
				""").param("series", seriesId).param("ids", ids).query(UUID.class).list());
	}

	@Override
	@Transactional(readOnly = true)
	public Set<UUID> added(SetScope set) {
		return new HashSet<>(items(set, true));
	}

	@Override
	@Transactional(readOnly = true)
	public List<UUID> removed(SetScope set) {
		return items(set, false);
	}

	private List<UUID> items(SetScope set, boolean included) {
		return jdbc.sql("""
				SELECT e.item_id FROM set_edits e JOIN items i ON i.id = e.item_id AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL
				WHERE e.scope_id = :scope AND e.set_value = :value AND e.included = :included ORDER BY e.edited_at DESC, i.title
				""")
			.param("scope", set.scopeId())
			.param("value", set.value())
			.param("included", included)
			.query(UUID.class)
			.list();
	}

	/** Al unir una carta repetida, lo añadido pasa a la que queda; si se había quitado, esa quita ya no hace falta. */
	void itemMerged(UUID source, UUID target) {
		jdbc.sql("""
				UPDATE set_edits e SET item_id = :target WHERE e.item_id = :source AND e.included
				  AND NOT EXISTS (SELECT 1 FROM set_edits o WHERE o.scope_id = e.scope_id AND o.set_value = e.set_value AND o.item_id = :target)
				""").param("target", target).param("source", source).update();
		jdbc.sql("""
				UPDATE set_edits e SET scope_id = :target WHERE e.scope_id = :source AND e.set_value = ''
				  AND NOT EXISTS (SELECT 1 FROM set_edits o WHERE o.scope_id = :target AND o.set_value = '' AND o.item_id = e.item_id)
				""").param("target", target).param("source", source).update();
		jdbc.sql("DELETE FROM set_edits WHERE item_id = :source OR scope_id = :source").param("source", source).update();
	}

}
