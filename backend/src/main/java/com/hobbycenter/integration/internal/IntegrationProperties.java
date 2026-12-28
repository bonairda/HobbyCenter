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
		@DefaultValue Provider tmdb, @DefaultValue Provider tcgdex, @DefaultValue Provider ygoprodeck,
		@DefaultValue Provider myanimelist, @DefaultValue Provider letterboxd, @DefaultValue Provider trakt,
		@DefaultValue Provider optcg, @DefaultValue Provider musicbrainz, @DefaultValue Provider listenbrainz,
		@DefaultValue Provider tcgcsv, @DefaultValue Provider boardgamegeek, @DefaultValue Provider wikidata,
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
		tcgdex = tcgdex.orDefaults("https://api.tcgdex.net/v2", "https://assets.tcgdex.net/,https://images.pokemontcg.io/,https://tcgplayer-cdn.tcgplayer.com/", Duration.ofMillis(50));
		// Solo se leen listas de personas (ADR-135): de aquí no se descargan imágenes
		myanimelist = myanimelist.orDefaults("https://api.myanimelist.net/v2", "", Duration.ofMillis(400));
		letterboxd = letterboxd.orDefaults("https://letterboxd.com", "", Duration.ofMillis(1000));
		trakt = trakt.orDefaults("https://api.trakt.tv", "", Duration.ofMillis(300));
		optcg = optcg.orDefaults("https://optcgapi.com/api", "https://optcgapi.com/media/,https://tcgplayer-cdn.tcgplayer.com/",
				Duration.ofMillis(200));
		// MusicBrainz admite una petición por segundo; las portadas son de Cover Art Archive (ADR-234)
		musicbrainz = musicbrainz.orDefaults("https://musicbrainz.org/ws/2", "https://coverartarchive.org/",
				Duration.ofMillis(1100));
		listenbrainz = listenbrainz.orDefaults("https://api.listenbrainz.org/1", "", Duration.ofMillis(350));
		// Datos de TCGplayer, sin clave; piden no pasar de unas diez peticiones por segundo (ADR-246)
		tcgcsv = tcgcsv.orDefaults("https://tcgcsv.com/tcgplayer", "https://tcgplayer-cdn.tcgplayer.com/", Duration.ofMillis(150));
		boardgamegeek = boardgamegeek.orDefaults("https://boardgamegeek.com/xmlapi2", "https://cf.geekdo-images.com/",
				Duration.ofMillis(2000));
		wikidata = wikidata.orDefaults("https://query.wikidata.org", "", Duration.ofMillis(1000));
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
	 * Proveedor de la Fase 13 (AniList, Scryfall, Rebrickable, Open Library, TMDB, TCGdex,
	 * YGOPRODeck, OPTCG, MusicBrainz, ListenBrainz, TCGCSV, BoardGameGeek, Wikidata).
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
