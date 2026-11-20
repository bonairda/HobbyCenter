package com.hobbycenter.community;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Lectura de comunidad para otros módulos: Moderation (reportes de posts) y Social
 * (actividad de topics nuevos).
 */
public interface CommunityCatalog {

	/** Post no borrado que {@code viewer} puede leer (moderación de la plataforma ve cualquiera). */
	Optional<PostRef> post(UUID postId, UUID viewer);

	/** Topics vivos de comunidades públicas vivas, por id. */
	Map<UUID, TopicRef> publicTopics(Collection<UUID> topicIds);

	/**
	 * @param path ruta de la web al post (topic con ancla)
	 */
	record PostRef(UUID id, UUID topicId, UUID authorId, String excerpt, String path) {
	}

	record TopicRef(UUID id, String title, String communitySlug, String communityName) {
	}

}
