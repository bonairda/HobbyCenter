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
import com.hobbycenter.content.internal.ItemDtos.PendingCountView;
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

	/** @param same en qué coinciden y {@code different} en qué no, con su nombre en el idioma de quien mira */
	record DuplicatePair(ItemCardView item, ItemCardView other, double similarity, List<String> same,
			List<String> different) {
	}

	/** @param pending items del hobby que faltan por comparar: puede haber más parejas */
	record Duplicates(List<DuplicatePair> pairs, long total, long pending) {
	}

	private final JdbcClient jdbc;

	private final ItemRepository items;

	private final ItemViews views;

	private final HobbyCatalog catalog;

	private final Clock clock;

	private final ItemConflicts conflicts;

	private final DuplicateIndex index;

	CatalogQualityService(JdbcClient jdbc, ItemRepository items, ItemViews views, HobbyCatalog catalog, Clock clock,
			ItemConflicts conflicts, DuplicateIndex index) {
		this.index = index;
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
			    """ + CardSets.IN_ADMIN_SECTION + """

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
	PageResponse<Incomplete> incomplete(String hobby, String section, String type, Missing missing, Priority priority,
			int page, int size) {
		int pageSize = Math.clamp(size, 1, 100);
		int pageNumber = Math.max(page, 0);
		List<ContentTypeSummary> types = types(hobby, type);
		String sectionAttr = CardSets.sectionAttribute(types, section);
		Map<UUID, Map<String, Map<String, String>>> required = requiredAttributes(types);
		if (required.isEmpty()) {
			return new PageResponse<>(List.of(), pageNumber, pageSize, 0, 0);
		}
		String filter = incompleteFilter(missing, priority);
		long total = jdbc.sql(INCOMPLETE + "SELECT count(*) FROM q WHERE " + filter)
			.param("types", typeIds(required))
			.param("sectionAttr", sectionAttr)
			.param("section", section)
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
			.param("sectionAttr", sectionAttr)
			.param("section", section)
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
	IncompleteCounts incompleteCounts(String hobby, String section, String type) {
		List<ContentTypeSummary> types = types(hobby, type);
		String sectionAttr = CardSets.sectionAttribute(types, section);
		Map<UUID, Map<String, Map<String, String>>> required = requiredAttributes(types);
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
			.param("sectionAttr", sectionAttr)
			.param("section", section)
			.param("keys", typeKeys(required))
			.query(IncompleteCounts.class)
			.single();
	}

	/** Cuántos hay por completar de cada hobby y sección: lo que sale sin elegir nada (ADR-193). */
	@Transactional(readOnly = true)
	List<PendingCountView> incompleteByHobby() {
		List<ContentTypeSummary> types = types(null, null);
		Map<UUID, Map<String, Map<String, String>>> required = requiredAttributes(types);
		if (required.isEmpty()) {
			return List.of();
		}
		return byHobby(types, jdbc.sql(INCOMPLETE + """
				SELECT x.content_type_id AS type, coalesce(x.attributes ->> (CAST(:groups AS jsonb) ->> x.content_type_id::text), '') AS section,
				       count(*) AS n
				FROM q JOIN items x ON x.id = q.id WHERE\s""" + incompleteFilter(null, null) + " GROUP BY 1, 2")
			.param("types", typeIds(required))
			.param("sectionAttr", (String) null)
			.param("section", (String) null)
			.param("keys", typeKeys(required))
			.param("groups", sectionAttributes(types)));
	}

	/** Cuántas parejas de posibles duplicados hay de cada hobby y sección (ADR-193). */
	@Transactional(readOnly = true)
	List<PendingCountView> duplicatesByHobby() {
		List<ContentTypeSummary> types = types(null, null);
		if (types.isEmpty()) {
			return List.of();
		}
		List<UUID> typeIds = types.stream().map(ContentTypeSummary::id).toList();
		return byHobby(types, jdbc.sql("""
				SELECT i.content_type_id AS type, coalesce(i.attributes ->> (CAST(:groups AS jsonb) ->> i.content_type_id::text), '') AS section,
				       count(*) AS n
				FROM item_duplicates d JOIN items i ON i.id = d.item_id JOIN items b ON b.id = d.other_id
				WHERE i.content_type_id IN (:types) AND b.content_type_id = i.content_type_id
				  AND i.deleted_at IS NULL AND i.status = 'PUBLISHED'
				  AND b.deleted_at IS NULL AND b.status = 'PUBLISHED'
				  AND NOT hc_item_conflict(i.release_date, i.attributes, b.release_date, b.attributes,
				                           CAST(:groupings AS jsonb) -> i.content_type_id::text)
				  AND NOT EXISTS (SELECT 1 FROM item_duplicate_dismissals x WHERE x.item_id = i.id AND x.other_id = b.id)
				GROUP BY 1, 2
				""")
			.param("types", typeIds)
			.param("groupings", conflicts.groupings(typeIds))
			.param("groups", sectionAttributes(types)));
	}

	/** {@code {"<tipo>": "<atributo que lo divide en secciones>"}}. */
	private static String sectionAttributes(List<ContentTypeSummary> types) {
		return types.stream()
			.filter(t -> t.sectionAttribute() != null)
			.map(t -> "\"" + t.id() + "\":\"" + t.sectionAttribute() + "\"")
			.collect(Collectors.joining(",", "{", "}"));
	}

	private static List<PendingCountView> byHobby(List<ContentTypeSummary> types, JdbcClient.StatementSpec query) {
		Map<UUID, String> hobbies = types.stream()
			.collect(Collectors.toMap(ContentTypeSummary::id, ContentTypeSummary::hobbySlug));
		record Row(String hobby, String section, long n) {
		}
		Map<String, Map<String, Long>> sums = new LinkedHashMap<>();
		query.query((rs, n) -> new Row(hobbies.get(rs.getObject("type", UUID.class)), rs.getString("section"), rs.getLong("n")))
			.list()
			.forEach(r -> sums.computeIfAbsent(r.hobby(), h -> new LinkedHashMap<>()).merge(r.section(), r.n(), Long::sum));
		List<PendingCountView> out = new ArrayList<>();
		sums.forEach((hobby, sections) -> sections
			.forEach((s, n) -> out.add(new PendingCountView(hobby, s.isEmpty() ? null : s, n))));
		return out;
	}

	/** Cuántos items publicados hay por completar (para el resumen de administración). */
	@Transactional(readOnly = true)
	long countIncomplete() {
		Map<UUID, Map<String, Map<String, String>>> required = requiredAttributes(types(null, null));
		String section = null;
		String sectionAttr = null;
		if (required.isEmpty()) {
			return 0;
		}
		return jdbc.sql(INCOMPLETE + "SELECT count(*) FROM q WHERE " + incompleteFilter(null, null))
			.param("types", typeIds(required))
			.param("sectionAttr", sectionAttr)
			.param("section", section)
			.param("keys", typeKeys(required))
			.query(Long.class)
			.single();
	}

	// --- Posibles duplicados ----------------------------------------------------------------

	/**
	 * Parejas de items publicados de un hobby (y de su sección, si se divide) con títulos parecidos,
	 * las más parecidas primero, sin las descartadas ni las que son de otro año o, en cartas, de otra
	 * edición (ADR-148). Las prepara {@link DuplicateIndex} en segundo plano (ADR-192).
	 */
	@Transactional(readOnly = true)
	Duplicates duplicates(String hobby, String section, String type, int limit, int offset) {
		List<ContentTypeSummary> types = types(hobby, type);
		List<UUID> typeIds = types.stream().map(ContentTypeSummary::id).toList();
		record Pair(UUID a, UUID b, double score, long total, UUID type, List<String> same, List<String> different) {
		}
		// Se vuelve a mirar si son distintos: pueden haber cambiado después de compararlos
		List<Pair> pairs = jdbc.sql("""
				SELECT i.id AS a, b.id AS b, d.similarity AS score, count(*) OVER () AS total,
				       i.content_type_id AS type, d.same, d.different
				FROM item_duplicates d JOIN items i ON i.id = d.item_id JOIN items b ON b.id = d.other_id
				WHERE i.content_type_id IN (:types) AND b.content_type_id = i.content_type_id
				  AND i.deleted_at IS NULL AND i.status = 'PUBLISHED'
				  AND b.deleted_at IS NULL AND b.status = 'PUBLISHED'
				""" + CardSets.IN_ADMIN_SECTION + """

				  AND NOT hc_item_conflict(i.release_date, i.attributes, b.release_date, b.attributes,
				                           CAST(:groupings AS jsonb) -> i.content_type_id::text)
				  AND NOT EXISTS (SELECT 1 FROM item_duplicate_dismissals x WHERE x.item_id = i.id AND x.other_id = b.id)
				ORDER BY score DESC, i.id, b.id
				LIMIT :limit OFFSET :offset
				""")
			.param("types", typeIds)
			.param("sectionAttr", CardSets.sectionAttribute(types, section))
			.param("section", section)
			.param("groupings", conflicts.groupings(typeIds))
			.param("limit", Math.clamp(limit, 1, 100))
			.param("offset", Math.max(offset, 0))
			.query((rs, n) -> new Pair(rs.getObject("a", UUID.class), rs.getObject("b", UUID.class),
					rs.getDouble("score"), rs.getLong("total"), rs.getObject("type", UUID.class), texts(rs, "same"),
					texts(rs, "different")))
			.list();
		LinkedHashSet<UUID> ids = new LinkedHashSet<>();
		pairs.forEach(p -> {
			ids.add(p.a());
			ids.add(p.b());
		});
		Map<UUID, ItemCardView> cards = items.findLive(List.copyOf(ids))
			.stream()
			.collect(Collectors.toMap(Item::getId, views::card));
		return new Duplicates(pairs.stream()
			.filter(p -> cards.containsKey(p.a()) && cards.containsKey(p.b()))
			.map(p -> new DuplicatePair(cards.get(p.a()), cards.get(p.b()), Math.round(p.score() * 100) / 100.0,
					names(p.type(), p.same()), names(p.type(), p.different())))
			.toList(), pairs.isEmpty() ? 0 : pairs.getFirst().total(), index.countPending(typeIds));
	}

	private static List<String> texts(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
		return List.of((String[]) rs.getArray(column).getArray());
	}

	private static final Map<String, Map<String, String>> SIGNALS = Map.of(DuplicateEvidence.TITLE,
			Map.of("es", "Título", "en", "Title"), DuplicateEvidence.CODE, Map.of("es", "Código de barras", "en", "Barcode"),
			DuplicateEvidence.DATE, Map.of("es", "Fecha", "en", "Date"), DuplicateEvidence.EDITIONS,
			Map.of("es", "Ediciones", "en", "Editions"), DuplicateEvidence.TAGS, Map.of("es", "Etiquetas", "en", "Tags"),
			DuplicateEvidence.COVER, Map.of("es", "Portada", "en", "Cover"));

	/** Cómo se llama cada señal o atributo; uno que ya no está en el schema no se dice. */
	private List<String> names(UUID type, List<String> keys) {
		Map<String, Map<String, String>> labels = new LinkedHashMap<>(SIGNALS);
		catalog.publishedSchema(type).ifPresent(s -> s.attributes().forEach(a -> labels.put(a.key(), a.label())));
		return keys.stream().filter(labels::containsKey).map(k -> I18n.resolve(labels.get(k))).toList();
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
