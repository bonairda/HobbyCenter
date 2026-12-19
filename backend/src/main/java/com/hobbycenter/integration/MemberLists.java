package com.hobbycenter.integration;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Listas públicas de una persona en otras webs (AniList, MyAnimeList, Letterboxd y Trakt), leídas
 * con su nombre de usuario (ADR-135). No se guarda nada de ellas: ni el nombre ni la lista.
 */
public interface MemberLists {

	/** Fichas que se pueden traer de una vez: cada una descarga imágenes. */
	int MAX_IMPORT = 20;

	/** Webs que se pueden leer ahora mismo para ese hobby. */
	List<ListSource> sources(UUID hobbyId);

	/**
	 * @throws com.hobbycenter.shared.web.ApiException 404 {@code list-user-not-found} (no existe o es
	 * privada), 422 {@code list-source-disabled}, 429 {@code list-rate-limited} o 502
	 * {@code list-source-unavailable}
	 */
	List<ListEntry> read(String source, UUID hobbyId, String username, UUID userId);

	/**
	 * Añade al catálogo lo que falta (hasta {@link #MAX_IMPORT}).
	 * @return item de cada uno; los que no se han podido traer no aparecen
	 */
	Map<String, UUID> importMissing(String source, Collection<String> externalIds, UUID userId);

	/**
	 * Lo que dice un fichero exportado de MyAnimeList (ADR-160), relacionado con el catálogo igual que
	 * su lista por nombre de usuario: el número de MyAnimeList se busca en AniList, así que no hace
	 * falta la clave de MyAnimeList.
	 * @return vacío si AniList no está activo para ese hobby (queda emparejar por título)
	 * @throws com.hobbycenter.shared.web.ApiException 502 {@code list-source-unavailable} si AniList no responde
	 */
	java.util.Optional<List<ListEntry>> fromMyAnimeListExport(UUID hobbyId, List<ExportEntry> entries);

	/** Código de la web con el que se piden después las fichas que faltan de un fichero de MyAnimeList. */
	String MYANIMELIST = "MYANIMELIST";

	/**
	 * Una obra de un fichero exportado de MyAnimeList.
	 * @param malId número de la obra en MyAnimeList (puede faltar)
	 * @param status COMPLETED, IN_PROGRESS, PLANNED, ON_HOLD, DROPPED o null
	 */
	record ExportEntry(boolean manga, String malId, String title, String status, Integer rating, Integer progress,
			LocalDate startedAt, LocalDate finishedAt, String notes) {
	}

	record ListSource(String code, String name) {
	}

	/**
	 * @param type código del tipo de contenido (ANIME, MANGA, MOVIE, SERIES)
	 * @param itemId el item, si ya está en el catálogo
	 * @param externalId id en la fuente del catálogo, si no está y se puede traer
	 * @param status COMPLETED, IN_PROGRESS, PLANNED, ON_HOLD, DROPPED o null
	 * @param rating de 1 a 10, o null
	 */
	record ListEntry(String type, UUID itemId, String externalId, String title, String status,
			Integer rating, Integer progress, LocalDate startedAt, LocalDate finishedAt, String notes) {
	}

}
