package com.hobbycenter.shared.cluster;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.hobbycenter.IntegrationTest;

/** Piezas para varias instancias: candado de tareas, límite de peticiones y avisos entre instancias. */
@IntegrationTest
class ClusterTests {

	@Autowired
	ClusterLock lock;

	@Autowired
	RateLimiter limiter;

	@Autowired
	ClusterEvents events;

	@Autowired
	JdbcClient jdbc;

	@Test
	void lockRunsOnceAtATimeAndExpires() {
		String name = "test." + UUID.randomUUID();
		AtomicBoolean nested = new AtomicBoolean(true);
		assertThat(lock.run(name, Duration.ofMinutes(5), () -> nested.set(lock.run(name, Duration.ofMinutes(5), () -> {
		})))).isTrue();
		assertThat(nested).isFalse();
		// Liberado al terminar: se puede volver a tomar
		assertThat(lock.run(name, Duration.ofMinutes(5), () -> {
		})).isTrue();
		// Una instancia caída deja el candado hasta que caduca
		jdbc.sql("UPDATE cluster_locks SET locked_until = now() + interval '1 hour', owner = 'otra' WHERE name = :n")
			.param("n", name)
			.update();
		assertThat(lock.run(name, Duration.ofMinutes(5), () -> {
		})).isFalse();
		jdbc.sql("UPDATE cluster_locks SET locked_until = now() - interval '1 second' WHERE name = :n").param("n", name).update();
		assertThat(lock.run(name, Duration.ofMinutes(5), () -> {
		})).isTrue();
	}

	@Test
	void rateLimiterCountsPerKeyAndWindow() {
		String key = "test|" + UUID.randomUUID();
		for (int i = 0; i < 3; i++) {
			assertThat(limiter.tryAcquire(key, 3, Duration.ofHours(1))).isTrue();
		}
		assertThat(limiter.tryAcquire(key, 3, Duration.ofHours(1))).isFalse();
		assertThat(limiter.tryAcquire(key + "-otra", 3, Duration.ofHours(1))).isTrue();
	}

	@Test
	void eventsReachSubscribers() throws InterruptedException {
		var received = new CopyOnWriteArrayList<String>();
		events.subscribe("hc_test_channel", received::add);
		Thread.sleep(300);
		Instant deadline = Instant.now().plusSeconds(10);
		while (received.isEmpty() && Instant.now().isBefore(deadline)) {
			events.publish("hc_test_channel", "hola");
			Thread.sleep(300);
		}
		assertThat(received).contains("hola");
	}

}
