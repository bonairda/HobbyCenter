package com.hobbycenter.community;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Lectura de comunidad para otros módulos: Moderation (reportes de posts), Social
 * (actividad de topics nuevos) y Dashboard (widget «Mis comunidades»).
 */
public interface CommunityCatalog {

	/** Post no borrado que {@code viewer} puede leer (moderación de la plataforma ve cualquiera). */
	Optional<PostRef> post(UUID postId, UUID viewer);

	/** Topics vivos de comunidades públicas vivas, por id. */
	Map<UUID, TopicRef> publicTopics(Collection<UUID> topicIds);

	/** Borra un post (moderación de la plataforma desde un reporte); false si no existía. */
	boolean removePost(UUID postId);

	/**
	 * Comunidades en las que {@code userId} es miembro activo, por última actividad.
	 * @param section solo las de esa sección del hobby (null = todas)
	 * @param includePrivate incluir las privadas (solo para el propio usuario)
	 */
	List<CommunityEntry> memberships(UUID userId, UUID hobbyId, String section, boolean includePrivate, int limit);

	/** Posts no borrados del usuario (incluidos los iniciales de sus topics). */
	long postCount(UUID userId);

	/**
	 * @param path ruta de la web al post (topic con ancla)
	 */
	record PostRef(UUID id, UUID topicId, UUID authorId, String excerpt, String path, UUID hobbyId) {
	}

	record TopicRef(UUID id, String title, String communitySlug, String communityName) {
	}

	/** @param lastPostAt último post de la comunidad (null si no hay ninguno) */
	record CommunityEntry(String slug, String name, String visibility, int memberCount, String role,
			String avatarUrl, Instant lastPostAt) {
	}

}
