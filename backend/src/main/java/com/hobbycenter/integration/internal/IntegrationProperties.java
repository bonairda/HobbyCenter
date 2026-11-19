package com.hobbycenter.integration.internal;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param encryptionKey clave AES-256 en Base64 (32 bytes) para cifrar las credenciales
 * @param maxScreenshots capturas que se importan por item
 * @param searchesPerMinute búsquedas externas por usuario y minuto
 */
@ConfigurationProperties("hobbycenter.integration")
record IntegrationProperties(String encryptionKey, @DefaultValue Igdb igdb, @DefaultValue("4") int maxScreenshots,
		@DefaultValue("20") int searchesPerMinute) {

	/**
	 * @param minInterval separación mínima entre peticiones (IGDB admite 4 por segundo)
	 */
	record Igdb(@DefaultValue("https://id.twitch.tv/oauth2/token") String tokenUrl,
			@DefaultValue("https://api.igdb.com/v4") String apiUrl,
			@DefaultValue("https://images.igdb.com/igdb/image/upload") String imageUrl,
			@DefaultValue("300ms") Duration minInterval, @DefaultValue("20s") Duration timeout) {
	}

}
