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

	record HobbySummary(UUID id, String slug, Map<String, String> name, Map<String, String> description, String icon,
			String color, List<EnabledModule> modules) {

		public boolean moduleEnabled(String code) {
			return modules.stream().anyMatch(m -> m.code().equals(code));
		}

	}

	/** Módulo habilitado en un hobby (y disponible en código). */
	record EnabledModule(String code, Map<String, Object> config, String requiredFeature) {
	}

	record PublishedSchema(UUID schemaId, UUID contentTypeId, int version, List<AttributeDef> attributes) {
	}

}
