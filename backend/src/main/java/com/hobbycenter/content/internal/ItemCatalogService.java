package com.hobbycenter.content.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.content.ItemCatalog;

@Service
@Transactional(readOnly = true)
class ItemCatalogService implements ItemCatalog {

	private final ItemRepository items;

	private final JdbcClient jdbc;

	ItemCatalogService(ItemRepository items, JdbcClient jdbc) {
		this.items = items;
		this.jdbc = jdbc;
	}

	@Override
	public Map<UUID, ItemSummary> find(Collection<UUID> ids) {
		if (ids.isEmpty()) {
			return Map.of();
		}
		return items.findLive(new HashSet<>(ids))
			.stream()
			.map(i -> new ItemSummary(i.getId(), i.getHobbyId(), i.getContentTypeId(), i.getTitle(),
					Map.copyOf(i.getTitleI18n()), i.getSlug(), i.getCoverFileId(), i.getReleaseDate(),
					i.getAttributes(), i.getStatus().name(), i.getMergedIntoId()))
			.collect(Collectors.toMap(ItemSummary::id, Function.identity()));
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
				       OR hc_unaccent(lower(title_i18n::text)) LIKE '%' || hc_unaccent(lower(:q)) || '%' ESCAPE '\\')
				""")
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
		// Solo letras y dígitos separados por espacios (sin comodines de LIKE): «Halo» no casa con «Halloween»
		return jdbc.sql("""
				SELECT id FROM (
				  SELECT id, trim(regexp_replace(hc_unaccent(lower(title)), '[^a-z0-9]+', ' ', 'g')) AS norm
				  FROM items
				  WHERE hobby_id = :hobby AND status = 'PUBLISHED' AND deleted_at IS NULL
				) i
				WHERE length(norm) >= 4
				  AND ' ' || trim(regexp_replace(hc_unaccent(lower(:text)), '[^a-z0-9]+', ' ', 'g')) || ' '
				      LIKE '% ' || norm || ' %'
				ORDER BY length(norm) DESC, id
				LIMIT :limit
				""")
			.param("hobby", hobbyId)
			.param("text", text)
			.param("limit", limit)
			.query(UUID.class)
			.list();
	}

}
