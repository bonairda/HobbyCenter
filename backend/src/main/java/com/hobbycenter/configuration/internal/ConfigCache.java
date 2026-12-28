package com.hobbycenter.configuration.internal;

import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import org.springframework.cache.Cache;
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

	/** Sube en cada vaciado: lo que se empezó a leer antes no se guarda (ADR-111). */
	private final AtomicLong generation = new AtomicLong();

	private final Object lock = new Object();

	ConfigCache(CacheManager cacheManager, ClusterEvents cluster) {
		this.cacheManager = cacheManager;
		this.cluster = cluster;
		cluster.subscribe(CHANNEL, payload -> evictLocal());
	}

	/**
	 * El valor en caché o, si no está, el que da {@code loader}. Solo se guarda si nadie vació la
	 * caché mientras se leía: una lectura que empezó antes de un commit trae lo de antes y, guardada
	 * después del vaciado, se quedaría para siempre (p. ej., un hobby recién activado que no aparece).
	 */
	@SuppressWarnings("unchecked")
	<T> T get(String name, Object key, Supplier<T> loader) {
		Cache cache = cacheManager.getCache(name);
		if (cache == null) {
			return loader.get();
		}
		long seen = seen();
		Cache.ValueWrapper hit = cache.get(key);
		if (hit != null) {
			return (T) hit.get();
		}
		T value = loader.get();
		synchronized (lock) {
			if (generation.get() == seen) {
				cache.put(key, value);
			}
		}
		return value;
	}

	/**
	 * Desde cuándo vale lo que se lee: dentro de una transacción, desde su primera lectura. Si después se vació la
	 * caché, su sesión de Hibernate sigue dando las entidades de antes, y no se pueden guardar para los demás.
	 */
	private long seen() {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			return generation.get();
		}
		if (TransactionSynchronizationManager.getResource(this) instanceof Long first) {
			return first;
		}
		long now = generation.get();
		TransactionSynchronizationManager.bindResource(this, now);
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				TransactionSynchronizationManager.unbindResourceIfPossible(ConfigCache.this);
			}
		});
		return now;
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
		synchronized (lock) {
			generation.incrementAndGet();
			clearAll();
		}
	}

	private void clearAll() {
		for (String name : new String[] { ACTIVE_HOBBIES, MENU, MENU_OVERRIDES, SETTINGS, CONTENT_TYPES, WIDGETS, THEMES }) {
			var cache = cacheManager.getCache(name);
			if (cache != null) {
				cache.clear();
			}
		}
	}

}
