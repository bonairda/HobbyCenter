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

	/** Atributos del schema publicado actual de un tipo de contenido. */
	Optional<PublishedSchema> publishedSchema(UUID contentTypeId);

	/** Tipos de contenido no borrados de todos los hobbies no borrados (cacheado). */
	List<ContentTypeSummary> contentTypes();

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
	 */
	record ContentTypeSummary(UUID id, UUID hobbyId, String hobbySlug, boolean hobbyActive, String code,
			Map<String, String> name, String icon, boolean collectible, boolean trackable, Integer schemaVersion,
			boolean sellable, SetGrouping setGrouping) {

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
	 */
	record SetGrouping(String key, String name, String number, String rarity, String group) {
	}

	record PublishedSchema(UUID schemaId, UUID contentTypeId, int version, List<AttributeDef> attributes) {
	}

}
