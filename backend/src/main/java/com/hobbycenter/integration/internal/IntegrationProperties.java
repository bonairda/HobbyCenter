package com.hobbycenter.integration.internal;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param encryptionKey clave AES-256 en Base64 (32 bytes) para cifrar las credenciales
 * @param maxScreenshots capturas que se importan por item
 * @param searchesPerMinute búsquedas externas por usuario y minuto
 * @param userAgent cabecera User-Agent de las peticiones (Scryfall y Open Library la piden)
 * @param allowPrivateAddresses las APIs configuradas desde administración pueden apuntar a
 * direcciones privadas o http (solo en local y en los tests; ADR-065)
 */
@ConfigurationProperties("hobbycenter.integration")
record IntegrationProperties(String encryptionKey, @DefaultValue Igdb igdb, @DefaultValue Provider anilist,
		@DefaultValue Provider scryfall, @DefaultValue Provider rebrickable, @DefaultValue Provider openlibrary,
		@DefaultValue Provider tmdb, @DefaultValue Provider pokemontcg, @DefaultValue Provider ygoprodeck,
		@DefaultValue("4") int maxScreenshots, @DefaultValue("20") int searchesPerMinute,
		@DefaultValue("HobbyCenter/1.0 (catalog importer)") String userAgent,
		@DefaultValue("false") boolean allowPrivateAddresses) {

	IntegrationProperties {
		anilist = anilist.orDefaults("https://graphql.anilist.co", "https://s4.anilist.co/", Duration.ofMillis(700));
		scryfall = scryfall.orDefaults("https://api.scryfall.com", "https://cards.scryfall.io/", Duration.ofMillis(100));
		rebrickable = rebrickable.orDefaults("https://rebrickable.com/api/v3/lego", "https://cdn.rebrickable.com/",
				Duration.ofMillis(1100));
		openlibrary = openlibrary.orDefaults("https://openlibrary.org", "https://covers.openlibrary.org/",
				Duration.ofMillis(300));
		tmdb = tmdb.orDefaults("https://api.themoviedb.org/3", "https://image.tmdb.org/t/p", Duration.ofMillis(50));
		// Sin clave, la API de Pokémon TCG admite unas 30 peticiones por minuto
		// Las imágenes de las cartas se sirven ahora también desde Scrydex
		pokemontcg = pokemontcg.orDefaults("https://api.pokemontcg.io/v2", "https://images.pokemontcg.io/,https://images.scrydex.com/",
				Duration.ofMillis(2100));
		ygoprodeck = ygoprodeck.orDefaults("https://db.ygoprodeck.com/api/v7", "https://images.ygoprodeck.com/",
				Duration.ofMillis(100));
	}

	/**
	 * @param minInterval separación mínima entre peticiones (IGDB admite 4 por segundo)
	 */
	record Igdb(@DefaultValue("https://id.twitch.tv/oauth2/token") String tokenUrl,
			@DefaultValue("https://api.igdb.com/v4") String apiUrl,
			@DefaultValue("https://images.igdb.com/igdb/image/upload") String imageUrl,
			@DefaultValue("300ms") Duration minInterval, @DefaultValue("20s") Duration timeout) {
	}

	/**
	 * Proveedor de la Fase 13 (AniList, Scryfall, Rebrickable, Open Library, TMDB, Pokémon TCG,
	 * YGOPRODeck).
	 * @param apiUrl base de la API
	 * @param imageUrl prefijo de las imágenes que se pueden descargar
	 * @param minInterval separación mínima entre peticiones (límites de cada proveedor)
	 */
	record Provider(String apiUrl, String imageUrl, Duration minInterval, @DefaultValue("20s") Duration timeout) {

		Provider orDefaults(String api, String image, Duration interval) {
			return new Provider(apiUrl == null ? api : apiUrl, imageUrl == null ? image : imageUrl,
					minInterval == null ? interval : minInterval, timeout == null ? Duration.ofSeconds(20) : timeout);
		}

	}

}
