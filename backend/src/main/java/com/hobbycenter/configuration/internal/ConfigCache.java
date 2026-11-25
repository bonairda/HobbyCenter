package com.hobbycenter.configuration.internal;

import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.cluster.ClusterEvents;

/**
 * Caché en memoria de las lecturas de configuración que se hacen en cada petición
 * (hobbies activos, menú). Se vacía entera en cada cambio de configuración: los
 * cambios son raros y así no hay invalidaciones parciales que olvidar.
 */
@Component
class ConfigCache {

	static final String ACTIVE_HOBBIES = "config.active-hobbies";

	static final String MENU = "config.menu";

	static final String MENU_OVERRIDES = "config.menu-overrides";

	static final String SETTINGS = "config.settings";

	static final String CONTENT_TYPES = "config.content-types";

	static final String WIDGETS = "config.widgets";

	static final String THEMES = "config.themes";

	private final CacheManager cacheManager;

	private final ClusterEvents cluster;

	static final String CHANNEL = "hc_config_cache";

	ConfigCache(CacheManager cacheManager, ClusterEvents cluster) {
		this.cacheManager = cacheManager;
		this.cluster = cluster;
		cluster.subscribe(CHANNEL, payload -> evictLocal());
	}

	/** Vacía las cachés de configuración de todas las instancias (ADR-054). */
	void evict() {
		evictLocal();
		cluster.publish(CHANNEL, "evict");
	}

	private void evictLocal() {
		for (String name : new String[] { ACTIVE_HOBBIES, MENU, MENU_OVERRIDES, SETTINGS, CONTENT_TYPES, WIDGETS, THEMES }) {
			var cache = cacheManager.getCache(name);
			if (cache != null) {
				cache.clear();
			}
		}
	}

}
