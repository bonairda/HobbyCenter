package com.hobbycenter.content;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Lectura de items del catálogo para otros módulos (p.ej. Collection). */
public interface ItemCatalog {

	/** Items no borrados por id (en cualquier estado). */
	Map<UUID, ItemSummary> find(Collection<UUID> ids);

	default Optional<ItemSummary> find(UUID id) {
		return Optional.ofNullable(find(Set.of(id)).get(id));
	}

	/** Subconjunto de {@code ids} cuyo título contiene {@code q} (sin acentos ni mayúsculas). */
	Set<UUID> matchingTitle(Collection<UUID> ids, String q);

	/**
	 * Items publicados de un hobby cuyo título (de 4 caracteres o más) aparece como palabras
	 * completas en {@code text}, sin acentos ni mayúsculas; los títulos más largos primero.
	 */
	List<UUID> mentionedIn(UUID hobbyId, String text, int limit);

	/**
	 * @param titleI18n títulos localizados (resolver con I18n; si no, {@code title})
	 */
	record ItemSummary(UUID id, UUID hobbyId, UUID contentTypeId, String title, Map<String, String> titleI18n,
			String slug, UUID coverFileId, LocalDate releaseDate, Map<String, Object> attributes, String status,
			UUID mergedIntoId) {

		public boolean published() {
			return "PUBLISHED".equals(status);
		}

	}

}
