package com.hobbycenter.shared.cluster;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Límite de peticiones compartido por todas las instancias (tabla {@code rate_limits}):
 * ventana fija por clave (p.ej. IP y endpoint, o usuario). Sustituye a los contadores en
 * memoria, que con varias instancias multiplicaban el límite.
 */
@Component
public class RateLimiter {

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final Clock clock;

	RateLimiter(JdbcClient jdbc, PlatformTransactionManager transactions, Clock clock) {
		this.jdbc = jdbc;
		this.tx = new TransactionTemplate(transactions);
		this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.clock = clock;
	}

	/** Cuenta una petición; {@code false} si la clave ya llegó al límite en esta ventana. */
	public boolean tryAcquire(String key, int limit, Duration window) {
		long size = window.toMillis();
		Instant start = Instant.ofEpochMilli(clock.millis() / size * size);
		Integer count = tx.execute(status -> jdbc.sql("""
				INSERT INTO rate_limits (key, window_start, count, expires_at) VALUES (:k, :w, 1, :exp)
				ON CONFLICT (key, window_start) DO UPDATE SET count = rate_limits.count + 1
				RETURNING count
				""")
			.param("k", key.length() > 200 ? key.substring(0, 200) : key)
			.param("w", Timestamp.from(start))
			.param("exp", Timestamp.from(start.plus(window)))
			.query(Integer.class)
			.single());
		return count != null && count <= limit;
	}

	/** La clave ya llegó al límite en esta ventana, sin contar nada: para topes que solo cuentan los fallos. */
	public boolean exhausted(String key, int limit, Duration window) {
		long size = window.toMillis();
		return jdbc.sql("SELECT count(*) > 0 FROM rate_limits WHERE key = :k AND window_start = :w AND count >= :l")
			.param("k", key.length() > 200 ? key.substring(0, 200) : key)
			.param("w", Timestamp.from(Instant.ofEpochMilli(clock.millis() / size * size)))
			.param("l", limit)
			.query(Boolean.class)
			.single();
	}

	/** Borra las ventanas pasadas (cualquier instancia; es idempotente). */
	@Scheduled(fixedDelay = 10, timeUnit = java.util.concurrent.TimeUnit.MINUTES)
	void purge() {
		jdbc.sql("DELETE FROM rate_limits WHERE expires_at < :now").param("now", Timestamp.from(clock.instant())).update();
	}

}
