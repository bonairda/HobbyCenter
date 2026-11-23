package com.hobbycenter.shared.cluster;

import java.lang.management.ManagementFactory;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.annotation.PostConstruct;

/**
 * Candado en base de datos para que una tarea programada se ejecute en una sola instancia
 * del backend a la vez (tabla {@code cluster_locks}, con caducidad por si la instancia muere
 * a mitad). Cada instancia intenta tomarlo; la que no lo consigue se salta esa ejecución.
 * Las operaciones del candado van en su propia transacción.
 */
@Component
public class ClusterLock {

	private static final Logger log = LoggerFactory.getLogger(ClusterLock.class);

	/** Para las tareas que no reciben el candado por constructor (ver {@link #exclusively}). */
	private static volatile ClusterLock instance;

	/** Identifica esta instancia en la tabla (diagnóstico). */
	static final String OWNER = ManagementFactory.getRuntimeMXBean().getName() + "/" + UUID.randomUUID().toString().substring(0, 8);

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final Clock clock;

	ClusterLock(JdbcClient jdbc, PlatformTransactionManager transactions, Clock clock) {
		this.jdbc = jdbc;
		this.tx = new TransactionTemplate(transactions);
		this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.clock = clock;
	}

	@PostConstruct
	void register() {
		instance = this;
	}

	/**
	 * Ejecuta la tarea si esta instancia consigue el candado {@code name} (válido como mucho
	 * {@code lease}); si otra lo tiene, no hace nada. Sin contexto de Spring (tests
	 * unitarios) se ejecuta directamente.
	 * @return si se ejecutó
	 */
	public static boolean exclusively(String name, Duration lease, Runnable task) {
		ClusterLock lock = instance;
		if (lock == null) {
			task.run();
			return true;
		}
		return lock.run(name, lease, task);
	}

	public boolean run(String name, Duration lease, Runnable task) {
		if (!acquire(name, lease)) {
			log.debug("Lock {} held by another instance, skipping", name);
			return false;
		}
		try {
			task.run();
			return true;
		}
		finally {
			release(name);
		}
	}

	boolean acquire(String name, Duration lease) {
		Timestamp now = Timestamp.from(clock.instant());
		Timestamp until = Timestamp.from(clock.instant().plus(lease));
		Integer rows = tx.execute(status -> jdbc.sql("""
				INSERT INTO cluster_locks (name, locked_until, owner) VALUES (:n, :until, :owner)
				ON CONFLICT (name) DO UPDATE SET locked_until = EXCLUDED.locked_until, owner = EXCLUDED.owner
				WHERE cluster_locks.locked_until <= :now
				""").param("n", name).param("until", until).param("owner", OWNER).param("now", now).update());
		return rows != null && rows > 0;
	}

	void release(String name) {
		tx.executeWithoutResult(status -> jdbc.sql("UPDATE cluster_locks SET locked_until = :now WHERE name = :n AND owner = :owner")
			.param("now", Timestamp.from(clock.instant()))
			.param("n", name)
			.param("owner", OWNER)
			.update());
	}

}
