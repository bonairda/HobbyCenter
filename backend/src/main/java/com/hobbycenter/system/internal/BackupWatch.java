package com.hobbycenter.system.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.hobbycenter.shared.admin.AdminMetrics;
import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.system.SystemEvents.BackupLate;

/**
 * Vigila que las copias de seguridad se sigan haciendo (ADR-252). Las hace otro contenedor, que
 * apunta en {@code backup_runs} de cuándo es la última. Avisa una vez por retraso, y a la segunda
 * comprobación: al encender el ordenador, la copia del día tarda unos minutos en salir.
 */
@Component
class BackupWatch implements AdminMetrics {

	private static final Logger log = LoggerFactory.getLogger(BackupWatch.class);

	/** Una al día, con margen. */
	static final Duration LATE = Duration.ofHours(26);

	private final JdbcClient jdbc;

	private final TransactionTemplate tx;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	BackupWatch(JdbcClient jdbc, TransactionTemplate tx, ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.events = events;
		this.clock = clock;
	}

	@Scheduled(fixedDelayString = "PT30M", initialDelayString = "PT30M")
	void check() {
		ClusterLock.exclusively("system.backup-watch", Duration.ofMinutes(5), this::checkNow);
	}

	void checkNow() {
		tx.executeWithoutResult(status -> jdbc
			.sql("UPDATE backup_runs SET late_checks = late_checks + 1 WHERE finished_at < :limit RETURNING kind, late_checks")
			.param("limit", limit())
			.query((rs, n) -> rs.getInt("late_checks") == 2 ? rs.getString("kind") : "")
			.list()
			.stream()
			.filter(kind -> !kind.isEmpty())
			.forEach(kind -> {
				log.warn("Backup {} is late: none finished in the last {} hours", kind, LATE.toHours());
				events.publishEvent(new BackupLate(kind));
			}));
	}

	/** Sin filas no hay copias que vigilar: no sale en el resumen. */
	@Override
	public List<AdminMetric> metrics() {
		return jdbc.sql("SELECT count(*) AS total, count(*) FILTER (WHERE finished_at < :limit) AS late FROM backup_runs")
			.param("limit", limit())
			.query((rs, n) -> rs.getLong("total") == 0 ? List.<AdminMetric>of()
					: List.of(new AdminMetric("lateBackups", Group.SYSTEM, rs.getLong("late"), "backup", "/admin", PERMISSION, 5)))
			.single();
	}

	private Timestamp limit() {
		return Timestamp.from(clock.instant().minus(LATE));
	}

	private static final String PERMISSION = "audit.read";

}
