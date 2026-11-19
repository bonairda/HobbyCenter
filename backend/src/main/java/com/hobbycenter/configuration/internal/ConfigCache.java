package com.hobbycenter.configuration.internal;

import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

/**
 * Caché en memoria de las lecturas de configuración que se hacen en cada petición
 * (hobbies activos, menú). Se vacía entera en cada cambio de configuración: los
 * cambios son raros y así no hay invalidaciones parciales que olvidar.
 */
@Component
class ConfigCache {

	static final String ACTIVE_HOBBIES = "config.active-hobbies";

	static final String MENU = "config.menu";

	static final String SETTINGS = "config.settings";

	private final CacheManager cacheManager;

	ConfigCache(CacheManager cacheManager) {
		this.cacheManager = cacheManager;
	}

	void evict() {
		for (String name : new String[] { ACTIVE_HOBBIES, MENU, SETTINGS }) {
			var cache = cacheManager.getCache(name);
			if (cache != null) {
				cache.clear();
			}
		}
	}

}
