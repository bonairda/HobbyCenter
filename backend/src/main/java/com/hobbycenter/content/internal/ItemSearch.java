package com.hobbycenter.content.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.AttributeType;
import com.hobbycenter.shared.web.ApiException;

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

	ItemSearch(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	enum Sort {

		RELEVANCE, TITLE, RELEASE_DATE, CREATED_AT, RATING

	}

	/**
	 * @param contentTypeIds tipos permitidos (null = todos; vacío = ninguno)
	 * @param statuses estados permitidos (vacío = todos)
	 */
	record Criteria(Collection<UUID> contentTypeIds, UUID hobbyId, UUID contentTypeId, String q,
			Collection<UUID> categoryIds, UUID tagId, List<AttrFilter> attributes, Set<Item.Status> statuses,
			UUID createdBy, Sort sort, boolean descending, int page, int size) {
	}

	/** Filtro sobre un atributo: lista de valores (OR) o rango [min, max]. */
	record AttrFilter(String key, AttributeType type, List<String> values, String min, String max) {
	}

	record Result(List<UUID> ids, long total) {
	}

	Result search(Criteria c) {
		if (c.contentTypeIds() != null && c.contentTypeIds().isEmpty()) {
			return new Result(List.of(), 0);
		}
		Map<String, Object> params = new LinkedHashMap<>();
		StringBuilder where = where(c, c.attributes(), params);
		String tsQuery = tsQuery(c.q());

		long total = bind(jdbc.sql("SELECT count(*) FROM items i WHERE " + where), params).query(Long.class)
			.single();
		if (total == 0) {
			return new Result(List.of(), 0);
		}
		String sql = "SELECT i.id FROM items i WHERE " + where + " ORDER BY " + orderBy(c, tsQuery != null)
				+ " LIMIT :limit OFFSET :offset";
		if (tsQuery != null && c.sort() == Sort.RELEVANCE) {
			params.put("q", c.q().trim());
		}
		params.put("limit", c.size());
		params.put("offset", (long) c.page() * c.size());
		List<UUID> ids = bind(jdbc.sql(sql), params).query(UUID.class).list();
		return new Result(ids, total);
	}

	/**
	 * Recuento por valor de un atributo de opciones (ENUM, MULTI_ENUM) o BOOLEAN con los
	 * filtros de la búsqueda salvo el del propio atributo, para que sus opciones no
	 * desaparezcan al elegir una.
	 */
	/** Valores como mucho por faceta: las listas abiertas (ediciones, ilustradores…) pueden ser largas. */
	static final int FACET_VALUES = 2000;

	Map<String, Long> facet(Criteria c, String key, AttributeType type) {
		if (c.contentTypeIds() != null && c.contentTypeIds().isEmpty()) {
			return Map.of();
		}
		Map<String, Object> params = new LinkedHashMap<>();
		List<AttrFilter> others = c.attributes().stream().filter(f -> !f.key().equals(key)).toList();
		StringBuilder where = where(c, others, params);
		params.put("fk", key);
		String value = switch (type) {
			case MULTI_ENUM -> "jsonb_array_elements_text(CASE WHEN jsonb_typeof(i.attributes->:fk) = 'array' THEN i.attributes->:fk ELSE '[]'::jsonb END)";
			default -> "i.attributes->>:fk";
		};
		Map<String, Long> counts = new LinkedHashMap<>();
		bind(jdbc.sql("SELECT v, count(*) FROM (SELECT " + value + " AS v FROM items i WHERE " + where
				+ ") f WHERE v IS NOT NULL GROUP BY v ORDER BY count(*) DESC, v LIMIT " + FACET_VALUES), params)
			.query((rs, n) -> counts.put(rs.getString(1), rs.getLong(2)))
			.list();
		return counts;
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
		int n = 0;
		for (AttrFilter f : attributes) {
			where.append(" AND ").append(condition(f, "a" + n++, params));
		}
		return where;
	}

	/** Sugerencias por título: primero los que empiezan por el texto, luego por parecido. */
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
		String sql = """
				SELECT i.id FROM items i
				WHERE i.deleted_at IS NULL AND i.status = 'PUBLISHED' AND i.content_type_id IN (:types)%s
				  AND hc_unaccent(lower(i.title)) LIKE '%%' || hc_unaccent(lower(:like)) || '%%' ESCAPE '\\'
				ORDER BY (hc_unaccent(lower(i.title)) LIKE hc_unaccent(lower(:like)) || '%%' ESCAPE '\\') DESC,
				         similarity(hc_unaccent(lower(i.title)), hc_unaccent(lower(:q))) DESC, i.title
				LIMIT :limit
				""".formatted(hobby);
		return bind(jdbc.sql(sql), params).query(UUID.class).list();
	}

	/** Puesto en su fuente (ADR-121); sin él, los más valorados aquí primero. */
	private static final String POPULARITY = "i.popularity_rank ASC NULLS LAST, i.rating_count DESC, i.rating_avg DESC NULLS LAST";

	private static String orderBy(Criteria c, boolean hasQuery) {
		String dir = c.descending() ? " DESC" : " ASC";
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
			case ENUM, URL, ITEM_REF -> anyContains(f, p, params, false);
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
		if (q == null) {
			return null;
		}
		List<String> words = new ArrayList<>();
		Matcher m = WORD.matcher(q.toLowerCase(Locale.ROOT));
		while (m.find() && words.size() < 8) {
			words.add(m.group() + ":*");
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
