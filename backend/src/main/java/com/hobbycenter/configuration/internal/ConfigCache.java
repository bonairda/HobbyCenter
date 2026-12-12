package com.hobbycenter.configuration.internal;

import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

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
		// Dentro de una transacción, otro hilo puede volver a llenar la caché con lo de antes del
		// commit (p. ej., un hobby aún sin activar): se vacía otra vez cuando el cambio ya es visible
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					evictLocal();
					cluster.publish(CHANNEL, "evict");
				}
			});
		}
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
