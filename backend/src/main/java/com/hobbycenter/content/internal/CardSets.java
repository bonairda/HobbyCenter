package com.hobbycenter.content.internal;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.configuration.HobbyCatalog.SetGrouping;
import com.hobbycenter.content.ItemCatalog.CatalogSet;
import com.hobbycenter.content.ItemCatalog.CatalogSetRef;
import com.hobbycenter.content.ItemCatalog.HobbyPart;
import com.hobbycenter.content.ItemCatalog.HobbySection;
import com.hobbycenter.content.ItemCatalog.SetMember;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.cache.ShortMemory;

/**
 * Sets de cartas (ADR-116): los items publicados de un tipo de contenido del mismo grupo (el juego),
 * con el mismo código y el mismo nombre de set ({@code hc_card_set}, ADR-185: el código solo no basta,
 * dos expansiones pueden compartirlo). Los nombres de los atributos vienen de la configuración del
 * tipo y van siempre como parámetros. Encima va lo que cambia el equipo a mano ({@link SetEditService},
 * ADR-379), salvo en {@link #setOf}, que es siempre la expansión de la que salió la carta.
 */
@Component
class CardSets {

	private static final Pattern LEADING_NUMBER = Pattern.compile("^(\\D*?)(\\d+)(.*)$");

	/** Orden natural del número de coleccionista: «2» antes que «10», «10a» después de «10». */
	static final Comparator<String> NATURAL = (a, b) -> {
		if (a == null || b == null) {
			return a == null ? (b == null ? 0 : 1) : -1;
		}
		Matcher ma = LEADING_NUMBER.matcher(a);
		Matcher mb = LEADING_NUMBER.matcher(b);
		if (ma.matches() && mb.matches()) {
			int prefix = ma.group(1).compareToIgnoreCase(mb.group(1));
			if (prefix != 0) {
				return prefix;
			}
			int num = new java.math.BigInteger(ma.group(2)).compareTo(new java.math.BigInteger(mb.group(2)));
			if (num != 0) {
				return num;
			}
			return ma.group(3).compareToIgnoreCase(mb.group(3));
		}
		return a.compareToIgnoreCase(b);
	};

	private final JdbcClient jdbc;

	private final HobbyCatalog hobbies;

	/** Iguales para todos y pedidos en cada visita: el menú, las secciones; «Explorar», las expansiones (ADR-208). */
	private final ShortMemory<List<ContentTypeSummary>, List<HobbySection>> sectionMemory;

	private final ShortMemory<ContentTypeSummary, List<CatalogSet>> setMemory;

	CardSets(JdbcClient jdbc, HobbyCatalog hobbies,
			@Value("${hobbycenter.catalog.memory:1m}") java.time.Duration memory) {
		this.sectionMemory = new ShortMemory<>(memory);
		this.setMemory = new ShortMemory<>(memory);
		this.jdbc = jdbc;
		this.hobbies = hobbies;
	}

	/** Tipos con sets de un hobby (o de todos si {@code hobbyId} es null). */
	private List<ContentTypeSummary> typesWithSets(UUID hobbyId) {
		return hobbies.publicContentTypes()
			.stream()
			.filter(t -> t.setGrouping() != null && (hobbyId == null || t.hobbyId().equals(hobbyId)))
			.toList();
	}

	/** Tipos que van por secciones, de un hobby (o de todos si {@code hobbyId} es null). */
	private List<ContentTypeSummary> typesWithSections(UUID hobbyId) {
		return hobbies.publicContentTypes()
			.stream()
			.filter(t -> t.sectionAttribute() != null && (hobbyId == null || t.hobbyId().equals(hobbyId)))
			.toList();
	}

	@Transactional(readOnly = true)
	List<HobbySection> sections(UUID hobbyId) {
		List<ContentTypeSummary> types = typesWithSections(hobbyId);
		return sectionMemory.get(types, () -> readSections(types));
	}

	private List<HobbySection> readSections(List<ContentTypeSummary> types) {
		// Dos tipos pueden compartir secciones: el primero manda y los demás se apuntan a ella
		Map<String, HobbySection> out = new java.util.LinkedHashMap<>();
		for (ContentTypeSummary type : types) {
			String attribute = type.sectionAttribute();
			Set<String> used = sectionsWithItems(type.id(), attribute);
			hobbies.publishedSchema(type.id())
				.flatMap(s -> s.attributes().stream().filter(a -> a.key().equals(attribute)).findFirst())
				.filter(a -> a.options() != null)
				.ifPresent(a -> a.options()
					.stream()
					.filter(o -> used.contains(o.value()))
					.forEach(o -> out.merge(type.hobbyId() + ":" + o.value(),
							new HobbySection(type.id(), attribute, o.value(), o.label(), List.of()),
							(s, more) -> new HobbySection(s.contentTypeId(), s.attribute(), s.code(), s.label(),
									java.util.stream.Stream.concat(s.others().stream(), java.util.stream.Stream.of(type.id())).toList()))));
		}
		return List.copyOf(out.values());
	}

	/** Atributo que separa las secciones entre esos tipos; null si no se pide sección o no se dividen. */
	static String sectionAttribute(Collection<ContentTypeSummary> types, String section) {
		if (section == null || section.isBlank()) {
			return null;
		}
		return types.stream()
			.map(ContentTypeSummary::sectionAttribute)
			.filter(java.util.Objects::nonNull)
			.findFirst()
			.orElse(null);
	}

	String sectionAttribute(UUID contentTypeId, String section) {
		return sectionAttribute(hobbies.publicContentTypes().stream().filter(t -> t.id().equals(contentTypeId)).toList(),
				section);
	}

	/** Para pedir en la administración lo que no tiene sección: un producto sin juego (ADR-192). */
	static final String NO_SECTION = "none";

	/** Como {@link #IN_SECTION}, admitiendo {@link #NO_SECTION}. */
	static final String IN_ADMIN_SECTION = " AND (CAST(:sectionAttr AS text) IS NULL"
			+ " OR COALESCE(NULLIF(i.attributes ->> CAST(:sectionAttr AS text), ''), '" + NO_SECTION + "') = :section)";

	/** Condición SQL de una sección sobre la tabla {@code i}, con los parámetros :sectionAttr y :section. */
	static final String IN_SECTION = " AND (CAST(:sectionAttr AS text) IS NULL OR i.attributes ->> CAST(:sectionAttr AS text) = :section)";

	/** De una vez para todo el tipo: preguntando por cada opción, las que no tienen nada recorrían el catálogo entero. */
	private Set<String> sectionsWithItems(UUID type, String attribute) {
		return new HashSet<>(jdbc.sql("""
				SELECT DISTINCT attributes ->> CAST(:attr AS text) FROM items
				WHERE content_type_id = :type AND status = 'PUBLISHED' AND deleted_at IS NULL
				  AND attributes ->> CAST(:attr AS text) IS NOT NULL
				""").param("type", type).param("attr", attribute).query(String.class).list());
	}

	@Transactional(readOnly = true)
	Map<UUID, String> sectionOf(Collection<UUID> itemIds) {
		Map<UUID, String> out = new java.util.HashMap<>();
		if (itemIds.isEmpty()) {
			return out;
		}
		for (ContentTypeSummary type : typesWithSections(null)) {
			jdbc.sql("""
					SELECT id, attributes ->> :attr AS section FROM items
					WHERE id IN (:ids) AND content_type_id = :type AND attributes ->> :attr IS NOT NULL
					""")
				.param("ids", itemIds)
				.param("type", type.id())
				.param("attr", type.sectionAttribute())
				.query((rs, n) -> out.put(rs.getObject("id", UUID.class), rs.getString("section")))
				.list();
		}
		return out;
	}

	@Transactional(readOnly = true)
	Set<UUID> inSection(Collection<UUID> itemIds, String section) {
		Set<UUID> out = new HashSet<>();
		if (itemIds.isEmpty()) {
			return out;
		}
		for (ContentTypeSummary type : typesWithSections(null)) {
			out.addAll(jdbc.sql("""
					SELECT id FROM items
					WHERE id IN (:ids) AND content_type_id = :type AND attributes ->> :attr = :value
					""")
				.param("ids", itemIds)
				.param("type", type.id())
				.param("attr", type.sectionAttribute())
				.param("value", section)
				.query(UUID.class)
				.list());
		}
		return out;
	}

	/** Secciones o, sin ellas, tipos de contenido (ADR-245). */
	@Transactional(readOnly = true)
	List<HobbyPart> parts(UUID hobbyId) {
		List<HobbyPart> out = sections(hobbyId).stream()
			.map(s -> new HobbyPart(s.code(), s.label(), true,
					hobbies.contentType(s.contentTypeId()).map(ContentTypeSummary::code).orElse(null)))
			.toList();
		if (out.isEmpty()) {
			out = hobbies.publicContentTypes()
				.stream()
				.filter(t -> t.hobbyId().equals(hobbyId))
				.map(t -> new HobbyPart(t.code(), t.name(), false, t.code()))
				.toList();
		}
		return out.size() > 1 ? out : List.of();
	}

	@Transactional(readOnly = true)
	Set<UUID> inPart(Collection<UUID> itemIds, UUID hobbyId, String part) {
		if (itemIds.isEmpty()) {
			return Set.of();
		}
		if (parts(hobbyId).stream().anyMatch(p -> p.section() && p.code().equals(part))) {
			return inSection(itemIds, part);
		}
		return hobbies.publicContentTypes()
			.stream()
			.filter(t -> t.hobbyId().equals(hobbyId) && t.code().equals(part))
			.findFirst()
			.<Set<UUID>>map(t -> new HashSet<>(jdbc.sql("SELECT id FROM items WHERE id IN (:ids) AND content_type_id = :type")
				.param("ids", itemIds)
				.param("type", t.id())
				.query(UUID.class)
				.list()))
			.orElse(Set.of());
	}

	@Transactional(readOnly = true)
	List<CatalogSet> sets(UUID hobbyId) {
		List<CatalogSet> out = new ArrayList<>();
		for (ContentTypeSummary type : typesWithSets(hobbyId)) {
			out.addAll(setMemory.get(type, () -> query(type, null)));
		}
		return out;
	}

	@Transactional(readOnly = true)
	Optional<CatalogSet> set(UUID contentTypeId, String value) {
		return hobbies.contentType(contentTypeId)
			.filter(t -> t.isPublic() && t.setGrouping() != null)
			.flatMap(t -> query(t, value).stream().findFirst().or(() -> formerSet(t, value)));
	}

	/**
	 * El set de una clave de antes de ADR-185 (solo el código o el nombre), o de uno que ha cambiado de
	 * nombre: el más grande con ese código. Los enlaces y avisos guardados siguen abriendo algo.
	 */
	private Optional<CatalogSet> formerSet(ContentTypeSummary type, String value) {
		String[] parts = value.split("~", 3);
		boolean current = parts.length == 3;
		String code = current ? parts[1] : value;
		if (code.isBlank()) {
			return Optional.empty();
		}
		return query(type, null).stream().filter(s -> {
			String[] p = s.value().split("~", 3);
			return current ? p[0].equals(parts[0]) && p[1].equals(code)
					: p[1].equals(code) || p[1].isEmpty() && p[2].equals(code);
		}).max(Comparator.comparingInt(CatalogSet::size));
	}

	private static String group(SetGrouping g) {
		return g.group() == null ? "" : g.group();
	}

	/**
	 * La portada es la que eligió la administración y, si no, la carta con imagen más cara. Si el tipo declara una rareza preferida, la más cara
	 * de esa rareza, si hay alguna (ADR-173).
	 */
	private List<CatalogSet> query(ContentTypeSummary type, String onlyValue) {
		SetGrouping g = type.setGrouping();
		return jdbc.sql("""
				SELECT k, max(nm) AS name, max(grp) AS grp, count(*) + coalesce(max(extra.n), 0) AS size, min(release_date) AS released,
				       (array_agg(id ORDER BY chosen DESC, (cover_file_id IS NULL), preferred DESC, price DESC NULLS LAST,
				                  release_date NULLS LAST, id))[1] AS cover
				FROM (SELECT id, release_date, cover_file_id,
				             EXISTS (SELECT 1 FROM set_covers c
				                     WHERE c.content_type_id = :type AND c.item_id = items.id
				                       AND c.set_value = hc_card_set(attributes, :key, :name, :grp)) AS chosen,
				             coalesce(attributes ->> :cover = :coverValue, false) AS preferred,
				             CASE WHEN jsonb_typeof(attributes -> :price -> 'amount') = 'number'
				                  THEN (attributes -> :price ->> 'amount')::numeric END AS price,
				             hc_card_set(attributes, :key, :name, :grp) AS k,
				             coalesce(nullif(attributes ->> :name, ''), attributes ->> :key) AS nm,
				             attributes ->> :grp AS grp
				      FROM items
				      WHERE content_type_id = :type AND status = 'PUBLISHED' AND deleted_at IS NULL
				        AND NOT EXISTS (SELECT 1 FROM set_edits e
				                        WHERE e.scope_id = :type AND e.item_id = items.id AND NOT e.included
				                          AND e.set_value = hc_card_set(attributes, :key, :name, :grp))) x
				     LEFT JOIN (SELECT e.set_value, count(*) AS n
				                FROM set_edits e JOIN items i ON i.id = e.item_id AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL
				                WHERE e.scope_id = :type AND e.included
				                  AND e.set_value IS DISTINCT FROM hc_card_set(i.attributes, :key, :name, :grp)
				                GROUP BY e.set_value) extra ON extra.set_value = k
				WHERE k IS NOT NULL AND k <> '' AND (CAST(:only AS text) IS NULL OR k = :only)
				GROUP BY k
				""")
			.param("key", g.key())
			.param("name", g.name())
			.param("grp", group(g))
			.param("cover", g.cover() == null ? "" : g.cover())
			.param("coverValue", g.coverValue() == null ? "" : g.coverValue())
			.param("price", g.price() == null ? "" : g.price())
			.param("type", type.id())
			.param("only", onlyValue)
			.query((rs, n) -> new CatalogSet(type.id(), type.hobbyId(), rs.getString("k"), rs.getString("name"),
					blankToNull(rs.getString("grp")), rs.getInt("size"),
					rs.getObject("released", LocalDate.class), rs.getObject("cover", UUID.class)))
			.list();
	}

	/** Si la portada del set la eligió la administración (ADR-173). */
	@Transactional(readOnly = true)
	boolean coverChosen(UUID contentTypeId, String value, UUID cover) {
		return jdbc.sql("""
				SELECT EXISTS (SELECT 1 FROM set_covers
				               WHERE content_type_id = :type AND set_value = :value AND item_id = :cover)
				""").param("type", contentTypeId).param("value", value).param("cover", cover).query(Boolean.class).single();
	}

	/** Pone una carta de portada de su expansión. */
	@Transactional
	void chooseCover(UUID itemId) {
		CatalogSetRef set = setOfCard(itemId);
		jdbc.sql("""
				INSERT INTO set_covers (content_type_id, set_value, item_id) VALUES (:type, :value, :item)
				ON CONFLICT (content_type_id, set_value) DO UPDATE SET item_id = excluded.item_id, chosen_at = now()
				""").param("type", set.contentTypeId()).param("value", set.value()).param("item", itemId).update();
		setMemory.clear();
	}

	/** La expansión de esa carta vuelve a tener la portada automática. */
	@Transactional
	void clearCover(UUID itemId) {
		CatalogSetRef set = setOfCard(itemId);
		jdbc.sql("DELETE FROM set_covers WHERE content_type_id = :type AND set_value = :value")
			.param("type", set.contentTypeId())
			.param("value", set.value())
			.update();
		setMemory.clear();
	}

	/** Al unir una carta repetida, la portada pasa a la que queda. */
	void coverMerged(UUID source, UUID target) {
		jdbc.sql("UPDATE set_covers SET item_id = :target WHERE item_id = :source")
			.param("target", target)
			.param("source", source)
			.update();
	}

	private CatalogSetRef setOfCard(UUID itemId) {
		return Optional.ofNullable(setOf(List.of(itemId)).get(itemId))
			.orElseThrow(() -> ApiException.unprocessable("not-in-set", "The item is not in any expansion"));
	}

	/** De esas cartas, las que la fuente trae en esa expansión, se hayan quitado o no. */
	Set<UUID> own(UUID contentTypeId, String value, Collection<UUID> itemIds) {
		SetGrouping g = grouping(contentTypeId);
		return new HashSet<>(jdbc.sql("""
				SELECT id FROM items
				WHERE content_type_id = :type AND id IN (:ids) AND hc_card_set(attributes, :key, :name, :grp) = :value
				""")
			.param("type", contentTypeId)
			.param("ids", itemIds)
			.param("key", g.key())
			.param("name", g.name())
			.param("grp", group(g))
			.param("value", value)
			.query(UUID.class)
			.list());
	}

	/** Cuántas de esas son cartas publicadas del mismo juego que la expansión. */
	long sameGroup(UUID contentTypeId, String value, Collection<UUID> itemIds) {
		return jdbc.sql("""
				SELECT count(*) FROM items
				WHERE content_type_id = :type AND id IN (:ids) AND status = 'PUBLISHED' AND deleted_at IS NULL
				  AND coalesce(attributes ->> :grp, '') = split_part(:value, '~', 1)
				""")
			.param("type", contentTypeId)
			.param("ids", itemIds)
			.param("grp", group(grouping(contentTypeId)))
			.param("value", value)
			.query(Long.class)
			.single();
	}

	private SetGrouping grouping(UUID contentTypeId) {
		return hobbies.contentType(contentTypeId)
			.map(ContentTypeSummary::setGrouping)
			.orElseThrow(() -> ApiException.notFound("Set"));
	}

	/** Las expansiones han cambiado: se vuelven a contar. */
	void forget() {
		setMemory.clear();
	}

	/** Una añadida de otra expansión lleva su código delante («MEP103»): su número a secas ya es de otra carta. */
	static String foreignNumber(String code, String number) {
		return number == null || code == null || !Character.isDigit(number.charAt(0)) ? number : code + number;
	}

	/**
	 * Cartas del set por número (las que no tienen número, al final por título); las añadidas a mano,
	 * después de las suyas.
	 */
	@Transactional(readOnly = true)
	List<SetMember> members(UUID contentTypeId, String value) {
		Optional<ContentTypeSummary> type = hobbies.contentType(contentTypeId)
			.filter(t -> t.isPublic() && t.setGrouping() != null);
		if (type.isEmpty() || value == null) {
			return List.of();
		}
		SetGrouping g = type.get().setGrouping();
		record Row(UUID id, String number, String rarity, String title, boolean added) {
		}
		List<Row> rows = jdbc.sql("""
				SELECT id, attributes ->> :number AS number, attributes ->> :rarity AS rarity, title, false AS added, NULL AS code
				FROM items
				WHERE content_type_id = :type AND status = 'PUBLISHED' AND deleted_at IS NULL
				  AND hc_card_set(attributes, :key, :name, :grp) = :value
				  AND NOT EXISTS (SELECT 1 FROM set_edits e WHERE e.scope_id = :type AND e.set_value = :value
				                    AND e.item_id = items.id AND NOT e.included)
				UNION ALL
				SELECT i.id, i.attributes ->> :number, i.attributes ->> :rarity, i.title, true, i.attributes ->> :key
				FROM set_edits e JOIN items i ON i.id = e.item_id AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL
				WHERE e.scope_id = :type AND e.set_value = :value AND e.included
				  AND hc_card_set(i.attributes, :key, :name, :grp) IS DISTINCT FROM :value
				""")
			.param("number", g.number() == null ? "" : g.number())
			.param("rarity", g.rarity() == null ? "" : g.rarity())
			.param("type", contentTypeId)
			.param("key", g.key())
			.param("name", g.name())
			.param("grp", group(g))
			.param("value", value)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class),
					foreignNumber(blankToNull(rs.getString(6)), blankToNull(rs.getString(2))), blankToNull(rs.getString(3)),
					rs.getString(4), rs.getBoolean(5)))
			.list();
		return rows.stream()
			.sorted(Comparator.comparing(Row::added)
				.thenComparing(Row::number, NATURAL)
				.thenComparing(Row::title, String.CASE_INSENSITIVE_ORDER)
				.thenComparing(Row::id))
			.map(r -> new SetMember(r.id(), r.number(), r.rarity()))
			.toList();
	}

	/** Todas las expansiones de cada carta: la suya, si no se ha quitado de ella, y a las que se ha añadido. */
	@Transactional(readOnly = true)
	Map<UUID, List<CatalogSetRef>> setsOf(Collection<UUID> itemIds) {
		Map<UUID, List<CatalogSetRef>> out = new HashMap<>();
		if (itemIds.isEmpty()) {
			return out;
		}
		setOf(itemIds).forEach((id, set) -> out.computeIfAbsent(id, k -> new ArrayList<>()).add(set));
		jdbc.sql("SELECT item_id, scope_id, set_value, included FROM set_edits WHERE item_id IN (:ids) AND set_value <> ''")
			.param("ids", itemIds)
			.query((rs, n) -> {
				CatalogSetRef set = new CatalogSetRef(rs.getObject(2, UUID.class), rs.getString(3));
				List<CatalogSetRef> sets = out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>());
				sets.remove(set);
				if (rs.getBoolean(4)) {
					sets.add(set);
				}
				return null;
			})
			.list();
		return out;
	}

	/** La expansión de la que salió cada carta (como mucho una), sin los cambios a mano. */
	@Transactional(readOnly = true)
	Map<UUID, CatalogSetRef> setOf(Collection<UUID> itemIds) {
		Map<UUID, CatalogSetRef> out = new HashMap<>();
		if (itemIds.isEmpty()) {
			return out;
		}
		for (ContentTypeSummary type : typesWithSets(null)) {
			SetGrouping g = type.setGrouping();
			jdbc.sql("""
					SELECT id, hc_card_set(attributes, :key, :name, :grp) AS k FROM items
					WHERE content_type_id = :type AND id IN (:ids) AND status = 'PUBLISHED' AND deleted_at IS NULL
					""")
				.param("key", g.key())
				.param("name", g.name())
				.param("grp", group(g))
				.param("type", type.id())
				.param("ids", itemIds)
				.query((rs, n) -> {
					String k = rs.getString(2);
					if (k != null && !k.isBlank()) {
						out.put(rs.getObject(1, UUID.class), new CatalogSetRef(type.id(), k));
					}
					return null;
				})
				.list();
		}
		return out;
	}

	/** Items de un hobby que son una serie (tienen algo que forma parte de ellos, ADR-101). */
	@Transactional(readOnly = true)
	List<UUID> seriesIn(UUID hobbyId) {
		return jdbc.sql("""
				SELECT DISTINCT x.s FROM (
				  SELECT target_item_id AS s FROM item_relations WHERE relation_type IN ('PART_OF', 'EXPANSION_OF')
				  UNION
				  SELECT source_item_id FROM item_relations WHERE relation_type = 'CONTAINS'
				) x JOIN items i ON i.id = x.s AND i.hobby_id = :h AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL
				""")
			.param("h", hobbyId)
			.query(UUID.class)
			.list();
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s;
	}

}
