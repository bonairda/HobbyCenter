package com.hobbycenter.steam.internal;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param frontendUrl web a la que vuelve la persona desde Steam
 * @param minInterval separación entre peticiones a la API
 * @param syncEvery cada cuánto se actualiza sola cada cuenta
 */
@ConfigurationProperties("hobbycenter.steam")
record SteamProperties(@DefaultValue("http://localhost:4200") String frontendUrl,
		@DefaultValue("https://api.steampowered.com") String apiUrl,
		@DefaultValue("https://steamcommunity.com/openid/login") String openidUrl,
		@DefaultValue("100ms") Duration minInterval, @DefaultValue("20s") Duration timeout,
		@DefaultValue("24h") Duration syncEvery) {
}
