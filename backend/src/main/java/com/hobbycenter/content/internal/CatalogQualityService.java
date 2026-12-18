package com.hobbycenter.content.internal;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.internal.ItemDtos.ItemCardView;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

/**
 * Calidad del catálogo (ADR-082): items publicados a los que les falta portada, descripción o
 * algún atributo obligatorio de su schema, y parejas de items del mismo tipo con títulos muy
 * parecidos (posibles duplicados) para fusionarlas o descartarlas de una vez.
 */
@Service
class CatalogQualityService {

	/** Similitud de trigramas a partir de la que dos títulos se consideran posible duplicado. */
	static final double DUPLICATE_SIMILARITY = 0.6;

	enum Missing {
		COVER, ATTRIBUTES, RELEASE_DATE, DESCRIPTION
	}

	/**
	 * Lo urgente que es completar un item, según lo más importante que le falte (ADR-150): alta, la
	 * portada o un dato obligatorio; media, la fecha (distingue a dos con el mismo título); baja,
	 * solo la descripción, que no cuenta como pendiente.
	 */
	enum Priority {
		HIGH, MEDIUM, LOW
	}

	record IncompleteCounts(long high, long medium, long low, long cover, long attributes, long releaseDate,
			long description) {
	}

	record Incomplete(ItemCardView item, Priority priority, boolean missingCover, boolean missingDescription,
			boolean missingReleaseDate, List<String> missingAttributes) {
	}

	record DuplicatePair(ItemCardView item, ItemCardView other, double similarity) {
	}

	private final JdbcClient jdbc;

	private final ItemRepository items;

	private final ItemViews views;

	private final HobbyCatalog catalog;

	private final Clock clock;

	private final ItemConflicts conflicts;

	CatalogQualityService(JdbcClient jdbc, ItemRepository items, ItemViews views, HobbyCatalog catalog, Clock clock,
			ItemConflicts conflicts) {
		this.conflicts = conflicts;
		this.jdbc = jdbc;
		this.items = items;
		this.views = views;
		this.catalog = catalog;
		this.clock = clock;
	}

	// --- Items incompletos -----------------------------------------------------------------

	/** Atributos obligatorios del schema publicado de cada tipo (clave → etiqueta). */
	private Map<UUID, Map<String, Map<String, String>>> requiredAttributes(List<ContentTypeSummary> types) {
		Map<UUID, Map<String, Map<String, String>>> out = new LinkedHashMap<>();
		for (ContentTypeSummary t : types) {
			Map<String, Map<String, String>> keys = new LinkedHashMap<>();
			catalog.publishedSchema(t.id())
				.ifPresent(s -> s.attributes()
					.stream()
					.filter(AttributeDef::required)
					.forEach(a -> keys.put(a.key(), a.label())));
			out.put(t.id(), keys);
		}
		return out;
	}

	private static final String INCOMPLETE = """
			WITH req AS (
			  SELECT CAST(r.type_id AS uuid) AS type_id, CAST(r.keys AS jsonb) AS keys
			  FROM unnest(CAST(:types AS text[]), CAST(:keys AS text[])) AS r(type_id, keys)
			), found AS (
			  SELECT i.id, i.updated_at,
			         i.cover_file_id IS NULL AS no_cover,
			         coalesce(btrim(i.description), '') = '' AS no_description,
			         i.release_date IS NULL AND coalesce(i.attributes ->> 'year', '') = '' AS no_date,
			         ARRAY(SELECT k FROM req, jsonb_array_elements_text(req.keys) k
			               WHERE req.type_id = i.content_type_id
			                 AND coalesce(i.attributes ->> k, '') IN ('', '[]', '{}')) AS no_attributes
			  FROM items i
			  WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED'
			    AND i.content_type_id IN (SELECT type_id FROM req)
			), q AS (
			  SELECT *, CASE WHEN no_cover OR cardinality(no_attributes) > 0 THEN 'HIGH'
			                 WHEN no_date THEN 'MEDIUM'
			                 WHEN no_description THEN 'LOW' END AS priority
			  FROM found
			)
			""";

	/** Sin elegir nada, lo pendiente de verdad: lo que solo no tiene descripción no sale. */
	private static String incompleteFilter(Missing missing, Priority priority) {
		String byPriority = priority == null ? null : "priority = '" + priority.name() + "'";
		if (missing == null) {
			return byPriority == null ? "priority IN ('HIGH', 'MEDIUM')" : byPriority;
		}
		String byMissing = switch (missing) {
			case COVER -> "no_cover";
			case DESCRIPTION -> "no_description";
			case RELEASE_DATE -> "no_date";
			case ATTRIBUTES -> "cardinality(no_attributes) > 0";
		};
		return byPriority == null ? byMissing : byMissing + " AND " + byPriority;
	}

	private List<ContentTypeSummary> types(String hobby, String type) {
		List<ContentTypeSummary> types = catalog.contentTypes()
			.stream()
			.filter(t -> t.schemaVersion() != null)
			.filter(t -> hobby == null || t.hobbySlug().equals(hobby))
			.filter(t -> type == null || t.code().equals(type))
			.toList();
		if (types.isEmpty() && (hobby != null || type != null)) {
			throw ApiException.notFound("Content type");
		}
		return types;
	}

	private String[] typeIds(Map<UUID, Map<String, Map<String, String>>> required) {
		return required.keySet().stream().map(UUID::toString).toArray(String[]::new);
	}

	private String[] typeKeys(Map<UUID, Map<String, Map<String, String>>> required) {
		return required.values()
			.stream()
			.map(keys -> keys.keySet()
				.stream()
				.map(k -> "\"" + k.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
				.collect(Collectors.joining(",", "[", "]")))
			.toArray(String[]::new);
	}

	@Transactional(readOnly = true)
	PageResponse<Incomplete> incomplete(String hobby, String type, Missing missing, Priority priority, int page,
			int size) {
		int pageSize = Math.clamp(size, 1, 100);
		int pageNumber = Math.max(page, 0);
		Map<UUID, Map<String, Map<String, String>>> required = requiredAttributes(types(hobby, type));
		if (required.isEmpty()) {
			return new PageResponse<>(List.of(), pageNumber, pageSize, 0, 0);
		}
		String filter = incompleteFilter(missing, priority);
		long total = jdbc.sql(INCOMPLETE + "SELECT count(*) FROM q WHERE " + filter)
			.param("types", typeIds(required))
			.param("keys", typeKeys(required))
			.query(Long.class)
			.single();
		record Row(UUID id, Priority priority, boolean noCover, boolean noDescription, boolean noDate,
				List<String> noAttributes) {
		}
		List<Row> rows = jdbc
			.sql(INCOMPLETE + "SELECT id, priority, no_cover, no_description, no_date, no_attributes FROM q WHERE " + filter
					+ " ORDER BY CASE priority WHEN 'HIGH' THEN 0 WHEN 'MEDIUM' THEN 1 ELSE 2 END, updated_at DESC, id LIMIT :limit OFFSET :offset")
			.param("types", typeIds(required))
			.param("keys", typeKeys(required))
			.param("limit", pageSize)
			.param("offset", (long) pageNumber * pageSize)
			.query((rs, n) -> new Row(rs.getObject("id", UUID.class),
					Priority.valueOf(rs.getString("priority")), rs.getBoolean("no_cover"),
					rs.getBoolean("no_description"), rs.getBoolean("no_date"),
					Arrays.asList((String[]) rs.getArray("no_attributes").getArray())))
			.list();
		Map<UUID, Item> byId = items.findLive(rows.stream().map(Row::id).toList())
			.stream()
			.collect(Collectors.toMap(Item::getId, Function.identity()));
		List<Incomplete> content = new ArrayList<>();
		for (Row r : rows) {
			Item item = byId.get(r.id());
			if (item == null) {
				continue;
			}
			Map<String, Map<String, String>> labels = required.getOrDefault(item.getContentTypeId(), Map.of());
			content.add(new Incomplete(views.card(item), r.priority(), r.noCover(), r.noDescription(), r.noDate(), r.noAttributes()
				.stream()
				.map(k -> labels.get(k) == null ? k : I18n.resolve(labels.get(k)))
				.toList()));
		}
		return new PageResponse<>(content, pageNumber, pageSize, total,
				(int) Math.ceil(total / (double) pageSize));
	}

	/** Cuántos hay de cada prioridad y sin cada cosa. */
	@Transactional(readOnly = true)
	IncompleteCounts incompleteCounts(String hobby, String type) {
		Map<UUID, Map<String, Map<String, String>>> required = requiredAttributes(types(hobby, type));
		if (required.isEmpty()) {
			return new IncompleteCounts(0, 0, 0, 0, 0, 0, 0);
		}
		return jdbc.sql(INCOMPLETE + """
				SELECT count(*) FILTER (WHERE priority = 'HIGH') AS high,
				       count(*) FILTER (WHERE priority = 'MEDIUM') AS medium,
				       count(*) FILTER (WHERE priority = 'LOW') AS low,
				       count(*) FILTER (WHERE no_cover) AS cover,
				       count(*) FILTER (WHERE cardinality(no_attributes) > 0) AS attributes,
				       count(*) FILTER (WHERE no_date) AS release_date,
				       count(*) FILTER (WHERE no_description) AS description
				FROM q
				""")
			.param("types", typeIds(required))
			.param("keys", typeKeys(required))
			.query(IncompleteCounts.class)
			.single();
	}

	/** Cuántos items publicados hay por completar (para el resumen de administración). */
	@Transactional(readOnly = true)
	long countIncomplete() {
		Map<UUID, Map<String, Map<String, String>>> required = requiredAttributes(types(null, null));
		if (required.isEmpty()) {
			return 0;
		}
		return jdbc.sql(INCOMPLETE + "SELECT count(*) FROM q WHERE " + incompleteFilter(null, null))
			.param("types", typeIds(required))
			.param("keys", typeKeys(required))
			.query(Long.class)
			.single();
	}

	// --- Posibles duplicados ----------------------------------------------------------------

	/**
	 * Parejas de items publicados del mismo tipo con títulos parecidos (similitud ≥ 0,6), las
	 * más parecidas primero, sin las descartadas ni las que son de otro año o, en cartas, de otra
	 * edición (ADR-148). Se busca hobby a hobby: el índice de
	 * trigramas del título hace la comparación.
	 */
	@Transactional(readOnly = true)
	List<DuplicatePair> duplicates(String hobby, String type, int limit, int offset) {
		UUID hobbyId = catalog.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby")).id();
		UUID typeId = type == null ? null
				: catalog.contentType(hobby, type).orElseThrow(() -> ApiException.notFound("Content type")).id();
		List<UUID> typeIds = catalog.publicContentTypes()
			.stream()
			.filter(t -> t.hobbyId().equals(hobbyId))
			.map(ContentTypeSummary::id)
			.toList();
		record Pair(UUID a, UUID b, double score) {
		}
		List<Pair> pairs = jdbc.sql("""
				SELECT a.id AS a, b.id AS b,
				       similarity(hc_unaccent(lower(a.title)), hc_unaccent(lower(b.title))) AS score
				FROM items a
				JOIN items b ON b.content_type_id = a.content_type_id AND b.id > a.id
				 AND hc_unaccent(lower(b.title)) % hc_unaccent(lower(a.title))
				WHERE a.hobby_id = :hobby AND a.deleted_at IS NULL AND a.status = 'PUBLISHED'
				  AND b.deleted_at IS NULL AND b.status = 'PUBLISHED'
				""" + (typeId == null ? "" : " AND a.content_type_id = :type") + """

				  AND similarity(hc_unaccent(lower(a.title)), hc_unaccent(lower(b.title))) >= :min
				  AND NOT hc_item_conflict(a.release_date, a.attributes, b.release_date, b.attributes,
				                           CAST(:groupings AS jsonb) -> a.content_type_id::text)
				  AND NOT EXISTS (SELECT 1 FROM item_duplicate_dismissals d WHERE d.item_id = a.id AND d.other_id = b.id)
				ORDER BY score DESC, a.id, b.id
				LIMIT :limit OFFSET :offset
				""")
			.param("hobby", hobbyId)
			.params(typeId == null ? Map.of() : Map.of("type", typeId))
			.param("min", DUPLICATE_SIMILARITY)
			.param("groupings", conflicts.groupings(typeIds))
			.param("limit", Math.clamp(limit, 1, 100))
			.param("offset", Math.max(offset, 0))
			.query((rs, n) -> new Pair(rs.getObject("a", UUID.class), rs.getObject("b", UUID.class),
					rs.getDouble("score")))
			.list();
		LinkedHashSet<UUID> ids = new LinkedHashSet<>();
		pairs.forEach(p -> {
			ids.add(p.a());
			ids.add(p.b());
		});
		Map<UUID, ItemCardView> cards = items.findLive(List.copyOf(ids))
			.stream()
			.collect(Collectors.toMap(Item::getId, views::card));
		return pairs.stream()
			.filter(p -> cards.containsKey(p.a()) && cards.containsKey(p.b()))
			.map(p -> new DuplicatePair(cards.get(p.a()), cards.get(p.b()), Math.round(p.score() * 100) / 100.0))
			.toList();
	}

	/** «No son el mismo»: la pareja deja de proponerse. */
	@Transactional
	void dismiss(UUID itemId, UUID otherId) {
		if (itemId.equals(otherId)) {
			throw ApiException.badRequest("validation", "Two different items are required");
		}
		if (items.findLive(List.of(itemId, otherId)).size() != 2) {
			throw ApiException.notFound("Item");
		}
		// El orden de la pareja es el de PostgreSQL (b.id > a.id en la búsqueda), no el de Java
		jdbc.sql("""
				INSERT INTO item_duplicate_dismissals (item_id, other_id, dismissed_by, dismissed_at)
				VALUES (LEAST(CAST(:a AS uuid), CAST(:b AS uuid)), GREATEST(CAST(:a AS uuid), CAST(:b AS uuid)), :by, :at)
				ON CONFLICT DO NOTHING
				""")
			.param("a", itemId)
			.param("b", otherId)
			.param("by", CurrentUser.id())
			.param("at", java.sql.Timestamp.from(clock.instant()))
			.update();
	}

}
