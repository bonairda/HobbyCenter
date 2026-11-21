package com.hobbycenter.news.internal;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param timeout tiempo máximo de conexión y de respuesta de una fuente
 * @param maxBytes tamaño máximo del feed descargado
 * @param maxEntries entradas que se leen de cada descarga (las primeras del feed)
 * @param allowPrivateAddresses permite fuentes en direcciones locales o privadas (solo
 * desarrollo y tests; en producción evita que una fuente apunte a la red interna)
 * @param retention antigüedad a partir de la cual se borran las noticias
 */
@ConfigurationProperties("hobbycenter.news")
record NewsProperties(@DefaultValue("15s") Duration timeout, @DefaultValue("2097152") int maxBytes,
		@DefaultValue("50") int maxEntries, @DefaultValue("false") boolean allowPrivateAddresses,
		@DefaultValue("365d") Duration retention) {
}
