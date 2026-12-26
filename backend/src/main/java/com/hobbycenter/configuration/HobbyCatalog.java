package com.hobbycenter.configuration;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Lectura de hobbies activos y sus schemas publicados para otros módulos. */
public interface HobbyCatalog {

	/** Hobbies ACTIVE ordenados por sort_order, con los módulos habilitados. */
	List<HobbySummary> activeHobbies();

	Optional<HobbySummary> activeHobby(String slug);

	/**
	 * Hobbies activos que no se ofrecen en menús, filtros ni Explorar (ADR-237): los que oculta la
	 * administración y los que aún no tienen nada publicado. Con un enlace se siguen abriendo.
	 */
	java.util.Set<UUID> hiddenHobbies();

	/** Atributos del schema publicado actual de un tipo de contenido. */
	Optional<PublishedSchema> publishedSchema(UUID contentTypeId);

	/** Tipos de contenido no borrados de todos los hobbies no borrados (cacheado). */
	List<ContentTypeSummary> contentTypes();

	/** Slug de cada hobby, por id. */
	default Map<UUID, String> hobbySlugs() {
		return contentTypes().stream()
			.collect(java.util.stream.Collectors.toMap(ContentTypeSummary::hobbyId, ContentTypeSummary::hobbySlug, (a, b) -> a));
	}

	/** Tipos visibles al público: hobby ACTIVE y schema publicado. */
	default List<ContentTypeSummary> publicContentTypes() {
		return contentTypes().stream().filter(ContentTypeSummary::isPublic).toList();
	}

	default Optional<ContentTypeSummary> contentType(UUID id) {
		return contentTypes().stream().filter(t -> t.id().equals(id)).findFirst();
	}

	default Optional<ContentTypeSummary> contentType(String hobbySlug, String code) {
		return contentTypes().stream()
			.filter(t -> t.hobbySlug().equals(hobbySlug) && t.code().equals(code))
			.findFirst();
	}

	/** Categorías no borradas de un hobby. */
	List<CategorySummary> categories(UUID hobbyId);

	/** Tags de un hobby más los globales. */
	List<TagSummary> tags(UUID hobbyId);

	/**
	 * @param schemaVersion versión del schema publicado actual; null si aún no tiene
	 * @param hobbyActive el hobby está ACTIVE
	 * @param sellable se puede anunciar en el mercado
	 */
	/**
	 * @param setGrouping qué atributos hacen de set de este tipo (ADR-116); null si sus items no van en
	 *     sets
	 * @param ownSection {@code content_types.section_attribute}; usar {@link #sectionAttribute()}
	 * @param ownPrice {@code content_types.price_attribute}; usar {@link #priceAttribute()}
	 */
	record ContentTypeSummary(UUID id, UUID hobbyId, String hobbySlug, boolean hobbyActive, String code,
			Map<String, String> name, String icon, boolean collectible, boolean trackable, Integer schemaVersion,
			boolean sellable, SetGrouping setGrouping, String ownSection, String ownPrice) {

		/**
		 * Atributo que divide el hobby en secciones (ADR-124, ADR-195): el propio del tipo o, si no lo
		 * tiene, el que agrupa sus sets (en las cartas, el juego). Null: no se divide.
		 */
		public String sectionAttribute() {
			return ownSection != null ? ownSection : setGrouping == null ? null : setGrouping.group();
		}

		/** Atributo con el precio de mercado (ADR-332): el propio del tipo o el de sus sets. Null: no tiene. */
		public String priceAttribute() {
			return ownPrice != null ? ownPrice : setGrouping == null ? null : setGrouping.price();
		}

		public boolean isPublic() {
			return hobbyActive && schemaVersion != null;
		}

	}

	record CategorySummary(UUID id, UUID parentId, String slug, Map<String, String> name) {
	}

	/** @param hobbyId null = tag global */
	record TagSummary(UUID id, UUID hobbyId, String slug, Map<String, String> name) {
	}

	record HobbySummary(UUID id, String slug, Map<String, String> name, Map<String, String> description, String icon,
			String color, List<EnabledModule> modules) {

		public boolean moduleEnabled(String code) {
			return modules.stream().anyMatch(m -> m.code().equals(code));
		}

		/**
		 * Unidades en las que se apunta por dónde va uno en un tipo de contenido (ADR-121), de
		 * {@code config.progress} del módulo TRACKING; vacío si el tipo no tiene nada que contar o el módulo
		 * está apagado. La primera es la principal: da el porcentaje y es la que se vota.
		 */
		public List<ProgressUnit> progressUnits(String typeCode) {
			return modules.stream()
				.filter(m -> m.code().equals("TRACKING"))
				.findFirst()
				.map(m -> ProgressUnit.parse(m.config(), typeCode))
				.orElse(List.of());
		}

	}

	/**
	 * @param code código en mayúsculas (p. ej. EPISODE)
	 * @param total atributo del item con cuántas tiene; puede ser null
	 * @param label nombre en singular; {@code plural}, en plural (i18n)
	 * @param ongoing valores del atributo {@code status} con los que saldrán más: llegar al último no es
	 * terminar, es ir al día (una serie en emisión, ADR-210)
	 * @param parts son partes sueltas (episodios, capítulos): se votan y se suman de una en una. Las páginas no
	 * ({@code "parts": false}, ADR-303)
	 */
	record ProgressUnit(String code, String total, Map<String, String> label, Map<String, String> plural,
			List<String> ongoing, boolean parts) {

		/** Clave dentro de {@code user_items.progress}. */
		public String key() {
			return code.toLowerCase(java.util.Locale.ROOT);
		}

		/** Cuántas tiene el item, o null si no se sabe. */
		public Integer totalOf(Map<String, Object> attributes) {
			return total != null && attributes != null && attributes.get(total) instanceof Number n && n.intValue() > 0
					? n.intValue() : null;
		}

		/** Ha llegado al final y no van a salir más. */
		public boolean finished(Map<String, Object> attributes, int value) {
			Integer all = totalOf(attributes);
			return all != null && value >= all
					&& !(attributes.get("status") instanceof String s && ongoing.contains(s));
		}

		static List<ProgressUnit> parse(Map<String, Object> config, String typeCode) {
			if (config == null || !(config.get("progress") instanceof Map<?, ?> byType)
					|| !(byType.get(typeCode) instanceof List<?> units)) {
				return List.of();
			}
			return units.stream()
				.filter(u -> u instanceof Map<?, ?> m && m.get("code") instanceof String c && c.matches("[A-Z][A-Z_]{0,29}")
						&& !c.equals("PERCENT") && !c.equals("COUNT"))
				.map(u -> {
					Map<?, ?> m = (Map<?, ?>) u;
					String code = (String) m.get("code");
					Map<String, String> label = text(m.get("label"), Map.of("es", code));
					return new ProgressUnit(code, m.get("total") instanceof String t ? t : null, label,
							text(m.get("plural"), label), m.get("ongoing") instanceof List<?> o
									? o.stream().map(String::valueOf).toList() : List.of(),
							!Boolean.FALSE.equals(m.get("parts")));
				})
				.toList();
		}

		private static Map<String, String> text(Object raw, Map<String, String> fallback) {
			Map<String, String> out = new java.util.LinkedHashMap<>();
			if (raw instanceof Map<?, ?> m) {
				m.forEach((k, v) -> {
					if (v instanceof String s && !s.isBlank()) {
						out.put(String.valueOf(k), s);
					}
				});
			}
			return out.isEmpty() ? fallback : out;
		}

	}

	/** Módulo habilitado en un hobby (y disponible en código). */
	record EnabledModule(String code, Map<String, Object> config, String requiredFeature) {
	}

	/**
	 * Sets de un tipo de contenido (ADR-116): los items con el mismo valor en {@code key} (o, si está
	 * vacío, en {@code name}) forman un set.
	 * @param name atributo con el nombre del set
	 * @param number atributo con el número del item dentro del set (orden natural); puede ser null
	 * @param rarity atributo de rareza (ENUM); puede ser null
	 * @param group atributo que agrupa sets (p. ej. el juego, ENUM); puede ser null
	 * @param cover atributo que decide la portada (ADR-173); puede ser null
	 * @param coverValue valor de {@code cover} que tiene preferencia (p. ej. la rareza de las SAR)
	 * @param price atributo de precio (MONEY): a igualdad, la portada es la más cara; puede ser null
	 */
	record SetGrouping(String key, String name, String number, String rarity, String group, String cover,
			String coverValue, String price) {
	}

	record PublishedSchema(UUID schemaId, UUID contentTypeId, int version, List<AttributeDef> attributes) {
	}

}
