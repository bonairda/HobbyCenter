package com.hobbycenter.configuration.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

import com.hobbycenter.IntegrationTest;
import com.hobbycenter.configuration.HobbyCatalog;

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

	@Autowired
	HobbyCatalog hobbies;

	@Autowired
	JdbcClient jdbc;

	/**
	 * Una tarea larga que ya había leído los hobbies los vuelve a pedir tras un cambio: su sesión de Hibernate
	 * le da los de antes, que no se pueden guardar para los demás.
	 */
	@Test
	void aTransactionThatReadBeforeAnEvictionDoesNotKeepWhatItSaw() {
		String sql = "UPDATE hobbies SET icon = :icon WHERE slug = 'gaming'";
		String before = hobbies.activeHobby("gaming").orElseThrow().icon();
		cache.evict();
		try {
			tx.executeWithoutResult(status -> {
				hobbies.activeHobbies();
				CompletableFuture.runAsync(() -> tx.executeWithoutResult(other -> {
					jdbc.sql(sql).param("icon", "changed").update();
					cache.evict();
				})).join();
				// El vaciado vuelve también como aviso de las demás instancias: se lee cuando ya ha llegado
				CompletableFuture.runAsync(() -> { }, CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS)).join();
				hobbies.activeHobbies();
			});
			assertThat(hobbies.activeHobby("gaming").orElseThrow().icon()).isEqualTo("changed");
		}
		finally {
			jdbc.sql(sql).param("icon", before).update();
			cache.evict();
		}
	}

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

	/**
	 * Una lectura que empezó antes del vaciado y termina después no se guarda: traería lo de antes del
	 * commit y se quedaría (así fallaba a veces un test que activaba un hobby y usaba su item al momento).
	 */
	@Test
	void aReadThatSpansAnEvictionIsNotKept() {
		List<String> loaded = cache.get(ConfigCache.ACTIVE_HOBBIES, "spanning", () -> {
			cache.evict(); // el commit de otro hilo, mientras esta lectura sigue en curso
			return List.of("old");
		});
		assertThat(loaded).containsExactly("old");
		assertThat(caches.getCache(ConfigCache.ACTIVE_HOBBIES).get("spanning")).isNull();

		// El vaciado también vuelve como aviso de las demás instancias, y puede llegar entre las dos lecturas
		await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
			caches.getCache(ConfigCache.ACTIVE_HOBBIES).evict("spanning");
			assertThat(cache.<List<String>>get(ConfigCache.ACTIVE_HOBBIES, "spanning", () -> List.of("new")))
				.containsExactly("new");
			assertThat(cache.<List<String>>get(ConfigCache.ACTIVE_HOBBIES, "spanning", () -> List.of("other")))
				.containsExactly("new");
		});
	}

}
