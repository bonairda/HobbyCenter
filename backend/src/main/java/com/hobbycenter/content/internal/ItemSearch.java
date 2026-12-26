package com.hobbycenter.content.internal;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.AttributeType;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.cache.ShortMemory;

import tools.jackson.databind.json.JsonMapper;

/**
 * Búsqueda de items con SQL directo: texto completo ({@code search_vector}, prefijos)
 * más coincidencia parcial en el título (índice trigram), taxonomías y filtros
 * sobre atributos JSONB. Devuelve ids paginados; el servicio carga los items.
 */
@Component
class ItemSearch {

	private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final JdbcClient jdbc;

	/** Con menos resultados que estos contar es barato, y una ficha más o menos se nota: no se recuerda. */
	static final long WORTH = 1000;

	/** Una búsqueda pública sin texto: su condición y sus valores. */
	private record Key(String what, String where, Map<String, Object> params) {
	}

	private final ShortMemory<Key, Long> totals;

	private final ShortMemory<Key, Map<String, Map<String, Long>>> facetMemory;

	private final ShortMemory<Key, Map<String, Bounds>> boundsMemory;

	/** La primera página del catálogo, la que abre todo el mundo: ordenar decenas de miles cada vez cuesta (ADR-305). */
	private final ShortMemory<Key, List<UUID>> firstPages;

	ItemSearch(JdbcClient jdbc, @Value("${hobbycenter.catalog.search-memory:10m}") Duration memory,
			@Value("${hobbycenter.catalog.memory:1m}") Duration pageMemory) {
		this.firstPages = new ShortMemory<>(pageMemory);
		this.jdbc = jdbc;
		this.totals = new ShortMemory<>(memory);
		this.facetMemory = new ShortMemory<>(memory);
		this.boundsMemory = new ShortMemory<>(memory);
	}

	/** Lo publicado, igual para todos. Con texto no: cada búsqueda es distinta (ADR-286). */
	private static boolean shared(Criteria c) {
		return tsQuery(c.q()) == null && c.createdBy() == null && c.statuses().equals(Set.of(Item.Status.PUBLISHED));
	}

	private long total(Criteria c) {
		Map<String, Object> params = new LinkedHashMap<>();
		return total(c, where(c, c.attributes(), params).toString(), params);
	}

	private long total(Criteria c, String where, Map<String, Object> params) {
		Supplier<Long> count = () -> bind(jdbc.sql("SELECT count(*) FROM items i WHERE " + where), params)
			.query(Long.class)
			.single();
		return shared(c) ? totals.get(new Key("total", where, Map.copyOf(params)), count, n -> n >= WORTH) : count.get();
	}

	enum Sort {

		RELEVANCE, TITLE, RELEASE_DATE, CREATED_AT, RATING, PRICE

	}

	/**
	 * @param contentTypeIds tipos permitidos (null = todos; vacío = ninguno)
	 * @param statuses estados permitidos (vacío = todos)
	 * @param price atributo de precio de lo que se busca (cartas); null si no lo hay
	 */
	record Criteria(Collection<UUID> contentTypeIds, UUID hobbyId, UUID contentTypeId, String q,
			Collection<UUID> categoryIds, UUID tagId, List<AttrFilter> attributes, Set<Item.Status> statuses,
			UUID createdBy, Sort sort, boolean descending, int page, int size, String price, Released released) {
	}

	/** Entre qué días salió (ADR-242); cualquiera de los dos puede faltar. */
	record Released(LocalDate from, LocalDate to) {

		static final Released ANY = new Released(null, null);

		/** Años enteros: sirve también el año suelto de lo que no tiene día (libros). */
		boolean wholeYears() {
			return (from == null || from.getDayOfYear() == 1) && (to == null || to.plusDays(1).getDayOfYear() == 1);
		}

	}

	/** Filtro sobre un atributo: lista de valores (OR) o rango [min, max]. */
	record AttrFilter(String key, AttributeType type, List<String> values, String min, String max) {
	}

	record Result(List<UUID> ids, long total) {
	}

	/** Propuestas pendientes de un tipo por valor de su atributo de sección («» si no tiene). */
	Map<String, Long> pending(UUID contentTypeId, String sectionAttribute) {
		Map<String, Long> out = new java.util.LinkedHashMap<>();
		jdbc.sql("""
				SELECT coalesce(attributes ->> CAST(:attr AS text), ''), count(*) FROM items
				WHERE content_type_id = :type AND status = 'PENDING_REVIEW' AND deleted_at IS NULL
				GROUP BY 1 ORDER BY 1
				""")
			.param("attr", sectionAttribute)
			.param("type", contentTypeId)
			.query((rs, n) -> out.put(rs.getString(1), rs.getLong(2)))
			.list();
		return out;
	}

	Result search(Criteria c) {
		if (c.contentTypeIds() != null && c.contentTypeIds().isEmpty()) {
			return new Result(List.of(), 0);
		}
		Map<String, Object> params = new LinkedHashMap<>();
		StringBuilder where = where(c, c.attributes(), params);
		String tsQuery = tsQuery(c.q());

		long total = total(c, where.toString(), params);
		if (total == 0) {
			return new Result(List.of(), 0);
		}
		String sql = "SELECT i.id FROM items i WHERE " + where + " ORDER BY " + orderBy(c, tsQuery != null)
				+ " LIMIT :limit OFFSET :offset";
		if (tsQuery != null && c.sort() == Sort.RELEVANCE) {
			params.put("q", c.q().trim());
		}
		else if (c.price() != null && (c.sort() == Sort.RELEVANCE || c.sort() == Sort.PRICE)) {
			params.put("price", c.price());
		}
		params.put("limit", c.size());
		params.put("offset", (long) c.page() * c.size());
		Supplier<List<UUID>> page = () -> bind(jdbc.sql(sql), params).query(UUID.class).list();
		boolean first = c.page() == 0 && total >= WORTH && shared(c);
		return new Result(first ? firstPages.get(new Key("page", sql, Map.copyOf(params)), page) : page.get(), total);
	}

	/**
	 * Recuento por valor de un atributo de opciones (ENUM, MULTI_ENUM) o BOOLEAN con los
	 * filtros de la búsqueda salvo el del propio atributo, para que sus opciones no
	 * desaparezcan al elegir una.
	 */
	/** Valores como mucho por faceta: las listas abiertas (ediciones, ilustradores…) pueden ser largas. */
	static final int FACET_VALUES = 2000;

	/** Como valores de un {@link AttrFilter}: los items que no tienen ese dato. */
	static final List<String> MISSING = java.util.Collections.unmodifiableList(new ArrayList<>());

	/** Lo que cumple la búsqueda, por hobby. */
	Map<UUID, Long> countByHobby(Criteria c) {
		if (c.contentTypeIds() != null && c.contentTypeIds().isEmpty()) {
			return Map.of();
		}
		Map<String, Object> params = new LinkedHashMap<>();
		StringBuilder where = where(c, c.attributes(), params);
		Map<UUID, Long> out = new LinkedHashMap<>();
		bind(jdbc.sql("SELECT i.hobby_id, count(*) FROM items i WHERE " + where + " GROUP BY i.hobby_id ORDER BY 2 DESC"),
				params)
			.query((rs, n) -> out.put(rs.getObject(1, UUID.class), rs.getLong(2)))
			.list();
		return out;
	}

	/**
	 * Recuento por valor de cada atributo según la búsqueda. El filtro de un atributo no cuenta en su
	 * propia faceta (dentro de un atributo los valores se suman, OR). Los que no tienen filtro comparten
	 * búsqueda: se cuentan todos en una pasada (ADR-231).
	 */
	Map<String, Map<String, Long>> facets(Criteria c, List<String> keys) {
		// Cada item sale una vez por dato: el valor más repetido dice si la búsqueda es grande
		return remember(facetMemory, c, keys, () -> countFacets(c, keys),
				all -> all.values().stream().flatMap(v -> v.values().stream()).anyMatch(n -> n >= WORTH)
						// Un dato que no tiene nadie obliga a recorrerlo todo para no encontrar nada
						|| total(c) >= WORTH);
	}

	private <V> V remember(ShortMemory<Key, V> memory, Criteria c, List<String> keys, Supplier<V> loader,
			java.util.function.Predicate<V> worth) {
		if (!shared(c) || (c.contentTypeIds() != null && c.contentTypeIds().isEmpty())) {
			return loader.get();
		}
		Map<String, Object> params = new LinkedHashMap<>();
		StringBuilder where = where(c, c.attributes(), params);
		return memory.get(new Key(String.join(",", keys), where.toString(), Map.copyOf(params)), loader, worth);
	}

	private Map<String, Map<String, Long>> countFacets(Criteria c, List<String> keys) {
		Map<String, Map<String, Long>> out = new LinkedHashMap<>();
		perSearch(c, keys, (where, params) -> bind(jdbc.sql("""
				SELECT k, v, n FROM (
				  SELECT k, v, count(*) AS n, row_number() OVER (PARTITION BY k ORDER BY count(*) DESC, v) AS place
				  FROM (SELECT e.key AS k, x.v FROM items i CROSS JOIN LATERAL jsonb_each(i.attributes) e
				        CROSS JOIN LATERAL jsonb_array_elements_text(
				          CASE WHEN jsonb_typeof(e.value) = 'array' THEN e.value ELSE jsonb_build_array(e.value) END) AS x(v)
				        WHERE %s AND e.key IN (:facetKeys)) f
				  WHERE v IS NOT NULL GROUP BY k, v) r
				WHERE place <= %d ORDER BY k, place
				""".formatted(where, FACET_VALUES)), params)
			.query((rs, n) -> out.computeIfAbsent(rs.getString(1), k -> new LinkedHashMap<>())
				.put(rs.getString(2), rs.getLong(3)))
			.list());
		return out;
	}

	/** Entre qué valores están; el dinero, en céntimos. */
	record Bounds(java.math.BigDecimal min, java.math.BigDecimal max) {
	}

	/** El menor y el mayor de cada cifra según la búsqueda; las que no tiene ningún item no salen. */
	Map<String, Bounds> bounds(Criteria c, List<String> keys) {
		return remember(boundsMemory, c, keys, () -> findBounds(c, keys), b -> total(c) >= WORTH);
	}

	private Map<String, Bounds> findBounds(Criteria c, List<String> keys) {
		Map<String, Bounds> out = new LinkedHashMap<>();
		perSearch(c, keys, (where, params) -> bind(jdbc.sql("""
				SELECT k, min(v), max(v) FROM (
				  SELECT e.key AS k, CASE WHEN jsonb_typeof(e.value) = 'number' THEN (e.value #>> '{}')::numeric
				                          WHEN jsonb_typeof(e.value -> 'amount') = 'number'
				                          THEN (e.value ->> 'amount')::numeric END AS v
				  FROM items i CROSS JOIN LATERAL jsonb_each(i.attributes) e
				  WHERE %s AND e.key IN (:facetKeys)) f
				WHERE v IS NOT NULL GROUP BY k
				""".formatted(where)), params)
			.query((rs, n) -> out.put(rs.getString(1), new Bounds(rs.getBigDecimal(2), rs.getBigDecimal(3))))
			.list());
		return out;
	}

	private void perSearch(Criteria c, List<String> keys,
			java.util.function.BiConsumer<StringBuilder, Map<String, Object>> query) {
		if (keys.isEmpty() || (c.contentTypeIds() != null && c.contentTypeIds().isEmpty())) {
			return;
		}
		List<String> filtered = keys.stream().filter(k -> c.attributes().stream().anyMatch(f -> f.key().equals(k))).toList();
		List<List<String>> groups = new ArrayList<>();
		groups.add(keys.stream().filter(k -> !filtered.contains(k)).toList());
		filtered.forEach(k -> groups.add(List.of(k)));
		for (List<String> group : groups) {
			if (!group.isEmpty()) {
				Map<String, Object> params = new LinkedHashMap<>();
				StringBuilder where = where(c, c.attributes().stream().filter(f -> !group.contains(f.key())).toList(), params);
				params.put("facetKeys", group);
				query.accept(where, params);
			}
		}
	}

	private StringBuilder where(Criteria c, List<AttrFilter> attributes, Map<String, Object> params) {
		StringBuilder where = new StringBuilder("i.deleted_at IS NULL");
		if (c.contentTypeIds() != null) {
			where.append(" AND i.content_type_id IN (:types)");
			params.put("types", c.contentTypeIds());
		}
		if (!c.statuses().isEmpty()) {
			where.append(" AND i.status IN (:statuses)");
			params.put("statuses", c.statuses().stream().map(Enum::name).toList());
		}
		if (c.hobbyId() != null) {
			where.append(" AND i.hobby_id = :hobby");
			params.put("hobby", c.hobbyId());
		}
		if (c.contentTypeId() != null) {
			where.append(" AND i.content_type_id = :type");
			params.put("type", c.contentTypeId());
		}
		if (c.createdBy() != null) {
			where.append(" AND i.created_by = :createdBy");
			params.put("createdBy", c.createdBy());
		}
		String tsQuery = tsQuery(c.q());
		if (tsQuery != null) {
			where.append(" AND (i.search_vector @@ to_tsquery('simple', hc_unaccent(:tsq))"
					+ " OR hc_unaccent(lower(i.title)) LIKE '%' || hc_unaccent(lower(:like)) || '%' ESCAPE '\\')");
			params.put("tsq", tsQuery);
			params.put("like", escapeLike(c.q().trim()));
		}
		if (c.categoryIds() != null && !c.categoryIds().isEmpty()) {
			where.append(" AND EXISTS (SELECT 1 FROM item_categories ic WHERE ic.item_id = i.id"
					+ " AND ic.category_id IN (:categories))");
			params.put("categories", c.categoryIds());
		}
		if (c.tagId() != null) {
			where.append(" AND EXISTS (SELECT 1 FROM item_tags it WHERE it.item_id = i.id AND it.tag_id = :tag)");
			params.put("tag", c.tagId());
		}
		released(c.released(), where, params);
		int n = 0;
		for (AttrFilter f : attributes) {
			where.append(" AND ").append(condition(f, "a" + n++, params));
		}
		return where;
	}

	private static void released(Released r, StringBuilder where, Map<String, Object> params) {
		if (r.from() == null && r.to() == null) {
			return;
		}
		LocalDate from = r.from() == null ? LocalDate.of(1, 1, 1) : r.from();
		LocalDate to = r.to() == null ? LocalDate.of(9999, 12, 31) : r.to();
		params.put("releasedFrom", from);
		params.put("releasedTo", to);
		where.append(" AND (i.release_date BETWEEN :releasedFrom AND :releasedTo");
		if (r.wholeYears()) {
			where.append(" OR (i.release_date IS NULL AND length(i.attributes ->> 'year') = 4"
					+ " AND i.attributes ->> 'year' BETWEEN :yearFrom AND :yearTo)");
			params.put("yearFrom", "%04d".formatted(from.getYear()));
			params.put("yearTo", "%04d".formatted(to.getYear()));
		}
		where.append(")");
	}

	/**
	 * Sugerencias por título, otros nombres, edición y número: primero los que empiezan por el texto,
	 * luego por parecido. Si no hay ninguna, lo que se escribe parecido (erratas, ADR-186).
	 */
	List<UUID> autocomplete(Collection<UUID> contentTypeIds, UUID hobbyId, String sectionAttribute, String section,
			String q, int limit) {
		if (contentTypeIds.isEmpty() || q == null || q.trim().length() < 2) {
			return List.of();
		}
		Map<String, Object> params = new LinkedHashMap<>();
		params.put("types", contentTypeIds);
		params.put("q", q.trim());
		params.put("like", escapeLike(q.trim()));
		params.put("limit", limit);
		String hobby = "";
		if (hobbyId != null) {
			hobby = " AND i.hobby_id = :hobby";
			params.put("hobby", hobbyId);
		}
		if (sectionAttribute != null) {
			hobby += CardSets.IN_SECTION;
			params.put("sectionAttr", sectionAttribute);
			params.put("section", section);
		}
		// Los que empiezan por el texto van siempre primero: si ya llenan la lista, no hay que ordenar el resto,
		// que con «char» son 15.000 cartas de tipo «Character» (ADR-342)
		List<UUID> starting = bind(jdbc.sql("""
				SELECT i.id FROM items i
				WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id IN (:types)%s
				  AND hc_unaccent(lower(i.title)) LIKE hc_unaccent(lower(:like)) || '%%' ESCAPE '\\'
				ORDER BY similarity(hc_unaccent(lower(i.title)), hc_unaccent(lower(:q))) DESC,
				         i.popularity_rank NULLS LAST, i.title
				LIMIT :limit
				""".formatted(hobby)), params).query(UUID.class).list();
		if (starting.size() == limit) {
			return starting;
		}
		String names = nameQuery(q);
		if (names != null) {
			params.put("names", names);
		}
		String sql = """
				SELECT i.id FROM items i
				WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id IN (:types)%s
				  AND (hc_unaccent(lower(i.title)) LIKE '%%' || hc_unaccent(lower(:like)) || '%%' ESCAPE '\\'%s)
				ORDER BY (hc_unaccent(lower(i.title)) LIKE hc_unaccent(lower(:like)) || '%%' ESCAPE '\\') DESC,
				         similarity(hc_unaccent(lower(i.title)), hc_unaccent(lower(:q))) DESC,
				         i.popularity_rank NULLS LAST, i.title
				LIMIT :limit
				""".formatted(hobby, names == null ? ""
				: " OR i.search_vector @@ to_tsquery('simple', hc_unaccent(:names))");
		List<UUID> found = bind(jdbc.sql(sql), params).query(UUID.class).list();
		if (!found.isEmpty() || q.trim().length() < 4) {
			return found;
		}
		params.remove("like");
		params.remove("names");
		// El umbral solo vale en esta transacción; con <% se usa el índice de trigramas del título
		jdbc.sql("SELECT set_config('pg_trgm.word_similarity_threshold', '0.45', true)").query(String.class).single();
		return bind(jdbc.sql("""
				SELECT i.id FROM items i
				WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id IN (:types)%s
				  AND hc_unaccent(lower(:q)) <%% hc_unaccent(lower(i.title))
				ORDER BY word_similarity(hc_unaccent(lower(:q)), hc_unaccent(lower(i.title)))
				         + similarity(hc_unaccent(lower(:q)), hc_unaccent(lower(i.title))) DESC,
				         i.popularity_rank NULLS LAST, length(i.title), i.title
				LIMIT :limit
				""".formatted(hobby)), params).query(UUID.class).list();
	}

	/** Puesto en su fuente (ADR-121); sin él, los más valorados aquí primero. */
	private static final String POPULARITY = "i.popularity_rank ASC NULLS LAST, i.rating_count DESC, i.rating_avg DESC NULLS LAST";

	private static final String PRICE = """
			CASE WHEN jsonb_typeof(i.attributes -> :price -> 'amount') = 'number'
			     THEN (i.attributes -> :price ->> 'amount')::numeric END""";

	/** Cuánto dura una novedad en las cartas: las de las últimas expansiones salen antes (ADR-186). */
	private static final String RECENT = "coalesce(i.release_date >= current_date - 180, false) DESC, ";

	private static String orderBy(Criteria c, boolean hasQuery) {
		String dir = c.descending() ? " DESC" : " ASC";
		if (c.price() != null && !hasQuery && c.sort() == Sort.RELEVANCE) {
			// Sin buscar nada, en las cartas la popularidad es solo el orden de salida: lo más buscado es lo que más vale
			return RECENT + PRICE + " DESC NULLS LAST, " + POPULARITY + ", lower(i.title), i.id";
		}
		return switch (c.sort()) {
			// Buscando: título igual, que empieza así, que lo contiene y el resto; a igualdad, lo más popular
			case RELEVANCE -> (hasQuery ? """
					CASE WHEN hc_unaccent(lower(i.title)) = hc_unaccent(lower(:q)) THEN 0
					     WHEN hc_unaccent(lower(i.title)) LIKE hc_unaccent(lower(:like)) || '%' ESCAPE '\\' THEN 1
					     WHEN hc_unaccent(lower(i.title)) LIKE '%' || hc_unaccent(lower(:like)) || '%' ESCAPE '\\' THEN 2
					     ELSE 3 END, """ : "") + POPULARITY
					+ (hasQuery ? ", ts_rank(i.search_vector, to_tsquery('simple', hc_unaccent(:tsq))) DESC" : "")
					+ ", lower(i.title), i.id";
			case TITLE -> "lower(i.title)" + dir + ", i.id";
			case RELEASE_DATE -> "i.release_date" + dir + " NULLS LAST, i.id";
			case PRICE -> c.price() == null ? "lower(i.title), i.id"
					: PRICE + dir + " NULLS LAST, lower(i.title), i.id";
			case CREATED_AT -> "i.created_at" + dir + ", i.id";
			// Mejor nota primero (o peor con asc); sin reseñas al final, a igualdad más reseñas
			case RATING -> "i.rating_avg" + (c.descending() ? " DESC" : " ASC") + " NULLS LAST, i.rating_count DESC, i.popularity_rank ASC NULLS LAST, lower(i.title), i.id";
		};
	}

	private static String condition(AttrFilter f, String p, Map<String, Object> params) {
		params.put(p + "k", f.key());
		boolean range = f.min() != null || f.max() != null;
		return switch (f.type()) {
			case INTEGER, DECIMAL -> range ? numericRange("(i.attributes->>:" + p + "k)", "jsonb_typeof(i.attributes->:"
					+ p + "k) = 'number'", f, p, params) : anyContains(f, p, params, true);
			case MONEY -> numericRange("(i.attributes->:" + p + "k->>'amount')",
					"jsonb_typeof(i.attributes->:" + p + "k->'amount') = 'number'", requireRange(f), p, params);
			case DATE -> range ? textRange(f, p, params) : anyContains(f, p, params, false);
			case STRING, TEXT -> {
				params.put(p + "v", "%" + escapeLike(single(f)) + "%");
				yield "hc_unaccent(lower(i.attributes->>:" + p + "k)) LIKE hc_unaccent(lower(:" + p + "v)) ESCAPE '\\'";
			}
			case BOOLEAN -> {
				String v = single(f).toLowerCase(Locale.ROOT);
				if (!v.equals("true") && !v.equals("false")) {
					throw invalid(f);
				}
				params.put(p + "v", json(Map.of(f.key(), Boolean.parseBoolean(v))));
				yield "i.attributes @> CAST(:" + p + "v AS jsonb)";
			}
			case MULTI_ENUM -> {
				List<String> parts = new ArrayList<>();
				for (int j = 0; j < f.values().size(); j++) {
					params.put(p + "v" + j, json(Map.of(f.key(), List.of(f.values().get(j)))));
					parts.add("i.attributes @> CAST(:" + p + "v" + j + " AS jsonb)");
				}
				yield "(" + String.join(" OR ", parts) + ")";
			}
			case ENUM, URL, ITEM_REF -> {
				if (f.values() == MISSING) {
					// Sin ese dato: solo lo pide la administración (ADR-192)
					params.put(p + "k", f.key());
					yield "COALESCE(i.attributes ->> :" + p + "k, '') = ''";
				}
				yield anyContains(f, p, params, false);
			}
		};
	}

	private static AttrFilter requireRange(AttrFilter f) {
		if (f.min() == null && f.max() == null) {
			throw invalid(f);
		}
		return f;
	}

	private static String anyContains(AttrFilter f, String p, Map<String, Object> params, boolean numeric) {
		if (f.values().isEmpty()) {
			throw invalid(f);
		}
		List<String> parts = new ArrayList<>();
		for (int j = 0; j < f.values().size(); j++) {
			Object value = numeric ? number(f, f.values().get(j)) : f.values().get(j);
			params.put(p + "v" + j, json(Map.of(f.key(), value)));
			parts.add("i.attributes @> CAST(:" + p + "v" + j + " AS jsonb)");
		}
		return "(" + String.join(" OR ", parts) + ")";
	}

	private static String numericRange(String expr, String guard, AttrFilter f, String p, Map<String, Object> params) {
		StringBuilder sb = new StringBuilder("(").append(guard);
		if (f.min() != null) {
			params.put(p + "min", number(f, f.min()));
			sb.append(" AND ").append(expr).append("::numeric >= :").append(p).append("min");
		}
		if (f.max() != null) {
			params.put(p + "max", number(f, f.max()));
			sb.append(" AND ").append(expr).append("::numeric <= :").append(p).append("max");
		}
		return sb.append(")").toString();
	}

	private static final Pattern ISO_DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

	private static String textRange(AttrFilter f, String p, Map<String, Object> params) {
		StringBuilder sb = new StringBuilder("(i.attributes->>:").append(p).append("k IS NOT NULL");
		if (f.min() != null) {
			params.put(p + "min", date(f, f.min()));
			sb.append(" AND i.attributes->>:").append(p).append("k >= :").append(p).append("min");
		}
		if (f.max() != null) {
			params.put(p + "max", date(f, f.max()));
			sb.append(" AND i.attributes->>:").append(p).append("k <= :").append(p).append("max");
		}
		return sb.append(")").toString();
	}

	private static String date(AttrFilter f, String value) {
		if (!ISO_DATE.matcher(value).matches()) {
			throw invalid(f);
		}
		return value;
	}

	private static BigDecimal number(AttrFilter f, String value) {
		try {
			return new BigDecimal(value);
		}
		catch (NumberFormatException ex) {
			throw invalid(f);
		}
	}

	private static String single(AttrFilter f) {
		if (f.values().size() != 1) {
			throw invalid(f);
		}
		return f.values().get(0);
	}

	private static ApiException invalid(AttrFilter f) {
		return ApiException.badRequest("invalid-filter", "Invalid filter value for attribute " + f.key());
	}

	private static String json(Object value) {
		return JSON.writeValueAsString(value);
	}

	/** Palabras del texto como prefijos: «zeld bre» → {@code zeld:* & bre:*}. */
	static String tsQuery(String q) {
		return tsQuery(q, "");
	}

	/** Como {@link #tsQuery}, sin mirar la descripción: título, otros nombres, edición, número… */
	static String nameQuery(String q) {
		return tsQuery(q, "AB");
	}

	private static String tsQuery(String q, String weights) {
		if (q == null) {
			return null;
		}
		List<String> words = new ArrayList<>();
		Matcher m = WORD.matcher(q.toLowerCase(Locale.ROOT));
		while (m.find() && words.size() < 8) {
			words.add(m.group() + ":*" + weights);
		}
		return words.isEmpty() ? null : String.join(" & ", words);
	}

	static String escapeLike(String s) {
		return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec spec, Map<String, Object> params) {
		params.forEach(spec::param);
		return spec;
	}

}
