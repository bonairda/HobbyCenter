package com.hobbycenter.content.internal;

import com.hobbycenter.content.ItemCatalog.EditionSummary;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.content.ContentEvents.ItemRejected;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.CatalogSet;
import com.hobbycenter.content.ItemCatalog.CatalogSetRef;
import com.hobbycenter.content.ItemCatalog.SetMember;

@Service
@Transactional(readOnly = true)
class ItemCatalogService implements ItemCatalog {

	private final ItemRepository items;

	private final JdbcClient jdbc;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final EditionService editions;

	private final CardSets cardSets;

	private final ItemConflicts conflicts;

	private final MarketPrices prices;

	ItemCatalogService(ItemRepository items, JdbcClient jdbc, ApplicationEventPublisher events, Clock clock,
			EditionService editions, CardSets cardSets, ItemConflicts conflicts, MarketPrices prices) {
		this.prices = prices;
		this.conflicts = conflicts;
		this.editions = editions;
		this.cardSets = cardSets;
		this.items = items;
		this.jdbc = jdbc;
		this.events = events;
		this.clock = clock;
	}

	@Override
	@Transactional(readOnly = true)
	public java.util.Map<String, UUID> publishedByCodes(java.util.Collection<String> codes) {
		java.util.Map<String, UUID> out = new java.util.HashMap<>();
		if (codes.isEmpty()) {
			return out;
		}
		jdbc.sql("""
				SELECT DISTINCT ON (c.code) c.code, c.item_id FROM item_codes c JOIN items i ON i.id = c.item_id
				WHERE c.code IN (:codes) AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL
				ORDER BY c.code, c.created_at
				""").param("codes", codes).query((rs, n) -> out.put(rs.getString("code"), rs.getObject("item_id", UUID.class)))
			.list();
		return out;
	}

	@Override
	public Optional<UUID> proposer(UUID itemId) {
		return items.findLive(itemId).filter(i -> i.getOrigin() == Item.Origin.USER).map(Item::getCreatedBy);
	}

	@Override
	@Transactional
	public boolean hide(UUID itemId, String reason, UUID moderatorId) {
		Item item = items.findLive(itemId).orElse(null);
		if (item == null || (item.getStatus() != Item.Status.PUBLISHED && item.getStatus() != Item.Status.PENDING_REVIEW)) {
			return false;
		}
		String note = reason == null || reason.isBlank() ? null : reason.strip();
		if (note != null && note.length() > 500) {
			note = note.substring(0, 500);
		}
		item.reject(note, moderatorId, clock.instant());
		// Solo se avisa a quien lo propuso (no a quien lo creó como admin o importó)
		UUID proposer = item.getOrigin() == Item.Origin.USER ? item.getCreatedBy() : null;
		events.publishEvent(new ItemRejected(item.getId(), proposer, note, moderatorId));
		return true;
	}

	@Override
	public Map<UUID, ItemSummary> find(Collection<UUID> ids) {
		if (ids.isEmpty()) {
			return Map.of();
		}
		return items.findRows(new HashSet<>(ids))
			.stream()
			.map(ItemRow::summary)
			.collect(Collectors.toMap(ItemSummary::id, Function.identity()));
	}

	@Override
	@Transactional(readOnly = true)
	public Map<Wanted, SimilarItem> similarItems(UUID contentTypeId, String section, Collection<Wanted> wanted) {
		String attribute = cardSets.sectionAttribute(contentTypeId, section);
		String groupings = conflicts.groupings(List.of(contentTypeId));
		boolean cards = conflicts.grouping(contentTypeId) != null;
		record Found(UUID id, boolean conflict) {
		}
		Map<Wanted, Found> best = new java.util.LinkedHashMap<>();
		for (Wanted w : new java.util.LinkedHashSet<>(wanted)) {
			if (w.title() == null || w.title().isBlank()) {
				continue;
			}
			// Entre los que no contradicen nada, el más parecido; si no hay, el más parecido de los otros
			jdbc.sql("""
					SELECT id, conflict FROM (
					  SELECT i.id, similarity(hc_unaccent(lower(i.title)), hc_unaccent(lower(:title))) AS score,
					         hc_item_conflict(i.release_date, i.attributes, NULL, CAST(:wanted AS jsonb),
					                          CAST(:groupings AS jsonb) -> i.content_type_id::text) AS conflict
					  FROM items i
					  WHERE i.content_type_id = :type AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL
					    AND (CAST(:sectionAttr AS text) IS NULL OR i.attributes ->> CAST(:sectionAttr AS text) = :section)
					    AND hc_unaccent(lower(i.title)) % hc_unaccent(lower(:title))) x
					WHERE score >= :min
					ORDER BY conflict, score DESC, id
					LIMIT 1
					""")
				.param("type", contentTypeId)
				.param("sectionAttr", attribute)
				.param("section", section)
				.param("title", w.title())
				.param("wanted", conflicts.attributes(contentTypeId, w))
				.param("groupings", groupings)
				.param("min", DuplicateIndex.SIMILARITY)
				.query((rs, n) -> new Found(rs.getObject("id", UUID.class), rs.getBoolean("conflict")))
				.optional()
				.ifPresent(f -> best.put(w, f));
		}
		Map<UUID, ItemSummary> found = find(best.values().stream().map(Found::id).toList());
		Map<Wanted, SimilarItem> out = new java.util.LinkedHashMap<>();
		best.forEach((w, f) -> {
			if (found.containsKey(f.id())) {
				boolean knownPrint = !cards || w.set() != null && !w.set().isBlank();
				out.put(w, new SimilarItem(found.get(f.id()), f.conflict(), !f.conflict() && knownPrint));
			}
		});
		return out;
	}

	@Override
	public List<UUID> byCardNumber(UUID contentTypeId, String section, String number) {
		var grouping = conflicts.grouping(contentTypeId);
		if (grouping == null || grouping.number() == null || number == null || number.isBlank()) {
			return List.of();
		}
		String attribute = cardSets.sectionAttribute(contentTypeId, section);
		return jdbc.sql("""
				SELECT id FROM items
				WHERE content_type_id = :type AND status = 'PUBLISHED' AND deleted_at IS NULL
				  AND attributes @> jsonb_build_object(CAST(:key AS text), CAST(:number AS text))
				  AND (CAST(:sectionAttr AS text) IS NULL OR attributes ->> CAST(:sectionAttr AS text) = :section)
				ORDER BY CAST(attributes -> CAST(:price AS text) ->> 'amount' AS numeric) NULLS LAST, id
				LIMIT 20
				""")
			.param("type", contentTypeId)
			.param("key", grouping.number())
			.param("number", number)
			.param("sectionAttr", attribute)
			.param("section", section)
			.param("price", grouping.price() == null ? "" : grouping.price())
			.query(UUID.class)
			.list();
	}

	@Override
	public String distinction(ItemSummary item) {
		return ItemViews.distinction(item.releaseDate(), item.attributes(), conflicts.grouping(item.contentTypeId()));
	}

	@Override
	public MarketPrice market(ItemSummary item) {
		return prices.of(item.contentTypeId(), item.title(), item.attributes());
	}

	@Override
	public Optional<Long> marketCents(ItemSummary item) {
		return prices.cents(item.contentTypeId(), item.attributes());
	}

	@Override
	public Set<UUID> cheap(Collection<UUID> itemIds) {
		int min = prices.minCents();
		return find(itemIds).values()
			.stream()
			.filter(i -> marketCents(i).map(c -> c < min).orElse(false))
			.map(ItemSummary::id)
			.collect(java.util.stream.Collectors.toSet());
	}

	@Override
	public Set<UUID> matchingTitle(Collection<UUID> ids, String q) {
		if (ids.isEmpty() || q == null || q.isBlank()) {
			return Set.copyOf(ids);
		}
		return Set.copyOf(jdbc.sql("""
				SELECT id FROM items
				WHERE id IN (:ids) AND deleted_at IS NULL
				  AND (hc_unaccent(lower(title)) LIKE '%' || hc_unaccent(lower(:q)) || '%' ESCAPE '\\'
				       OR hc_unaccent(lower(title_i18n::text)) LIKE '%' || hc_unaccent(lower(:q)) || '%' ESCAPE '\\'
				       OR search_vector @@ to_tsquery('simple', hc_unaccent(:names)))
				""")
			// También por su edición, su número o sus otros nombres (ADR-186), pero no por la descripción
			.param("names", ItemSearch.nameQuery(q))
			.param("ids", ids)
			.param("q", ItemSearch.escapeLike(q.trim()))
			.query(UUID.class)
			.list());
	}

	@Override
	public List<UUID> mentionedIn(UUID hobbyId, String text, int limit) {
		if (hobbyId == null || text == null || text.isBlank()) {
			return List.of();
		}
		// Todas las frases seguidas del texto (hasta 15 palabras), buscadas por el índice del título: «Halo» no
		// casa con «Halloween», y no se recorre el catálogo entero por cada noticia
		return jdbc.sql("""
				WITH words AS (
				  SELECT string_to_array(
				    trim(regexp_replace(hc_unaccent(lower(:text)), '[^a-z0-9]+', ' ', 'g')), ' ') AS w
				), phrases AS (
				  SELECT DISTINCT array_to_string(w[i\\:i + n], ' ') AS p
				  FROM words, generate_series(1, cardinality(w)) i, generate_series(0, 14) n
				  WHERE i + n <= cardinality(w)
				)
				SELECT id FROM items
				WHERE hc_title_words(title) = ANY (ARRAY(SELECT p FROM phrases WHERE length(p) >= 4))
				  AND hobby_id = :hobby AND status = 'PUBLISHED' AND deleted_at IS NULL
				ORDER BY length(hc_title_words(title)) DESC, id
				LIMIT :limit
				""")
			.param("hobby", hobbyId)
			.param("text", text)
			.param("limit", limit)
			.query(UUID.class)
			.list();
	}

	@Override
	public List<EditionSummary> editions(UUID itemId) {
		return editions.list(itemId);
	}

	@Override
	public Map<UUID, EditionSummary> editionsById(java.util.Collection<UUID> ids) {
		return editions.byIds(ids);
	}

	@Override
	public Map<UUID, java.util.Set<UUID>> seriesOf(java.util.Collection<UUID> itemIds) {
		Map<UUID, java.util.Set<UUID>> out = new java.util.HashMap<>();
		if (itemIds.isEmpty()) {
			return out;
		}
		jdbc.sql("""
				SELECT m.member, m.series FROM (
				  SELECT source_item_id AS member, target_item_id AS series FROM item_relations
				  WHERE relation_type IN ('PART_OF', 'EXPANSION_OF') AND source_item_id IN (:ids)
				  UNION
				  SELECT target_item_id, source_item_id FROM item_relations
				  WHERE relation_type = 'CONTAINS' AND target_item_id IN (:ids)
				  UNION
				  SELECT target_item_id, target_item_id FROM item_relations
				  WHERE relation_type = 'EXPANSION_OF' AND target_item_id IN (:ids)
				) m WHERE NOT EXISTS (SELECT 1 FROM set_edits e
				                      WHERE e.scope_id = m.series AND e.set_value = '' AND e.item_id = m.member AND NOT e.included)
				UNION
				SELECT item_id, scope_id FROM set_edits WHERE item_id IN (:ids) AND set_value = '' AND included
				""")
			.param("ids", itemIds)
			.query((rs, n) -> out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new java.util.HashSet<>())
				.add(rs.getObject(2, UUID.class)))
			.list();
		return out;
	}

	@Override
	public Map<UUID, List<UUID>> seriesMembers(java.util.Collection<UUID> seriesIds) {
		Map<UUID, List<UUID>> out = new java.util.HashMap<>();
		if (seriesIds.isEmpty()) {
			return out;
		}
		jdbc.sql("""
				SELECT m.series, m.member FROM (
				  SELECT target_item_id AS series, source_item_id AS member, sort_order FROM item_relations
				  WHERE relation_type IN ('PART_OF', 'EXPANSION_OF') AND target_item_id IN (:ids)
				  UNION
				  SELECT source_item_id, target_item_id, sort_order FROM item_relations
				  WHERE relation_type = 'CONTAINS' AND source_item_id IN (:ids)
				  UNION
				  SELECT target_item_id, target_item_id, -1 FROM item_relations
				  WHERE relation_type = 'EXPANSION_OF' AND target_item_id IN (:ids)
				  UNION
				  SELECT scope_id, item_id, 2147483647 FROM set_edits WHERE scope_id IN (:ids) AND set_value = '' AND included
				) m JOIN items i ON i.id = m.member AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL
				WHERE NOT EXISTS (SELECT 1 FROM set_edits e
				                  WHERE e.scope_id = m.series AND e.set_value = '' AND e.item_id = m.member AND NOT e.included)
				GROUP BY m.series, m.member, i.release_date, i.title
				ORDER BY m.series, min(m.sort_order), i.release_date NULLS LAST, lower(i.title)
				""")
			.param("ids", seriesIds)
			.query((rs, n) -> out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new java.util.ArrayList<>())
				.add(rs.getObject(2, UUID.class)))
			.list();
		return out;
	}

	@Override
	public List<CatalogSet> catalogSets(UUID hobbyId) {
		return cardSets.sets(hobbyId);
	}

	@Override
	public List<HobbySection> sections(UUID hobbyId) {
		return cardSets.sections(hobbyId);
	}

	@Override
	public List<HobbyPart> parts(UUID hobbyId) {
		return cardSets.parts(hobbyId);
	}

	@Override
	public java.util.Set<UUID> inPart(Collection<UUID> itemIds, UUID hobbyId, String part) {
		return cardSets.inPart(itemIds, hobbyId, part);
	}

	@Override
	public Map<UUID, String> sectionOf(Collection<UUID> itemIds) {
		return cardSets.sectionOf(itemIds);
	}

	@Override
	public java.util.Set<UUID> inSection(Collection<UUID> itemIds, String section) {
		return cardSets.inSection(itemIds, section);
	}

	@Override
	public Optional<CatalogSet> catalogSet(UUID contentTypeId, String value) {
		return cardSets.set(contentTypeId, value);
	}

	@Override
	public List<SetMember> catalogSetMembers(UUID contentTypeId, String value) {
		return cardSets.members(contentTypeId, value);
	}

	@Override
	public boolean catalogSetCoverChosen(UUID contentTypeId, String value, UUID coverItemId) {
		return cardSets.coverChosen(contentTypeId, value, coverItemId);
	}

	@Override
	public Map<UUID, CatalogSetRef> catalogSetOf(Collection<UUID> itemIds) {
		return cardSets.setOf(itemIds);
	}

	@Override
	public Map<UUID, List<CatalogSetRef>> catalogSetsOf(Collection<UUID> itemIds) {
		return cardSets.setsOf(itemIds);
	}

	@Override
	public List<UUID> seriesIn(UUID hobbyId) {
		return cardSets.seriesIn(hobbyId);
	}

	@Override
	public List<UUID> releasedOn(java.time.LocalDate day) {
		return jdbc.sql("""
				SELECT id FROM items WHERE release_date = :day AND status = 'PUBLISHED' AND deleted_at IS NULL
				""")
			.param("day", java.sql.Date.valueOf(day))
			.query(UUID.class)
			.list();
	}

}
