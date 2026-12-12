package com.hobbycenter.configuration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.hobbycenter.IntegrationTest;

/**
 * La caché de configuración se vacía también después del commit (ADR-111): si otro hilo la vuelve a
 * llenar con lo de antes mientras la transacción sigue abierta, ese valor no sobrevive al commit.
 */
@IntegrationTest
class ConfigCacheTests {

	@Autowired
	ConfigCache cache;

	@Autowired
	CacheManager caches;

	@Autowired
	TransactionTemplate tx;

	@Test
	void aValueCachedBeforeTheCommitIsDiscardedAfterIt() {
		var activeHobbies = caches.getCache(ConfigCache.ACTIVE_HOBBIES);
		tx.executeWithoutResult(status -> {
			cache.evict();
			// Lo que haría otro hilo que lee antes del commit: guardar el estado anterior
			activeHobbies.put("stale", List.of());
			assertThat(activeHobbies.get("stale")).isNotNull();
		});
		assertThat(activeHobbies.get("stale")).isNull();
	}

	@Test
	void outsideATransactionItEmptiesAtOnce() {
		var activeHobbies = caches.getCache(ConfigCache.ACTIVE_HOBBIES);
		activeHobbies.put("stale", List.of());
		cache.evict();
		assertThat(activeHobbies.get("stale")).isNull();
	}

}
