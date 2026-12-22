package com.hobbycenter.news;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Lectura de noticias para otros módulos (widget de noticias del dashboard). */
public interface NewsCatalog {

	/** Últimas noticias visibles de esos hobbies, de la más reciente a la más antigua; con {@code section}, solo las de esa sección. */
	List<NewsEntry> latest(Collection<UUID> hobbyIds, String section, int limit);

	/**
	 * @param url enlace a la noticia original (fuera de la plataforma)
	 * @param source nombre de la fuente
	 */
	record NewsEntry(UUID id, String title, String url, String imageUrl, String source, UUID hobbyId,
			Instant publishedAt) {
	}

}
