package com.hobbycenter.integration.internal;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.shared.web.ApiException;

/**
 * Sincronización incremental programada: cada minuto revisa el {@code schedule_cron}
 * (hora de España, ADR-343) de las integraciones activas y lanza un job INCREMENTAL cuando toca, contando desde
 * la última sincronización guardada (así da igual qué instancia lo revise, ADR-054). Los jobs
 * que llevan más de {@link #STALE} sin dar señales (la instancia que los ejecutaba se reinició
 * o cayó) se marcan como fallidos, y una importación que falló a medias se reanuda sola (ADR-136).
 */
@Component
class IntegrationScheduler {

	private static final Logger log = LoggerFactory.getLogger(IntegrationScheduler.class);

	private final IntegrationRepository integrations;

	private final IntegrationJobRepository jobs;

	private final IntegrationService service;

	private final Clock clock;

	/** La hora de {@code schedule_cron}: la misma todo el año, también con el cambio de hora. */
	static final ZoneId ZONE = ZoneId.of("Europe/Madrid");

	/** Margen para no saltarse la primera vez si la revisión llega unos segundos tarde. */
	static final java.time.Duration FIRST_RUN_WINDOW = java.time.Duration.ofMinutes(5);

	/** Un job sin dar señales durante este tiempo se da por interrumpido. */
	static final java.time.Duration STALE = java.time.Duration.ofMinutes(30);

	/** Entre un intento y otro de volver a traer lo pendiente, si el anterior no acabó. */
	static final java.time.Duration RETRY_PENDING = java.time.Duration.ofHours(1);

	IntegrationScheduler(IntegrationRepository integrations, IntegrationJobRepository jobs,
			IntegrationService service, Clock clock) {
		this.integrations = integrations;
		this.jobs = jobs;
		this.service = service;
		this.clock = clock;
	}

	@EventListener(ApplicationReadyEvent.class)
	@Transactional
	public void failInterruptedJobs() {
		int n = jobs.failInterrupted(clock.instant(), clock.instant().minus(STALE));
		if (n > 0) {
			log.warn("{} integration job(s) were interrupted by a restart", n);
		}
	}

	/**
	 * Lo que una migración ha pedido volver a traer (ADR-138) se pide ya, sin esperar a la hora de cada
	 * fuente, que puede ser semanal o no tener (ADR-174). Primero las fuentes con menos por traer.
	 */
	private void refreshPending(Instant now) {
		record Pending(Integration integration, long count) {
		}
		integrations.findAll()
			.stream()
			.filter(i -> i.isActive() && i.getLastSyncAt() == null && service.credentialsReady(i))
			.filter(i -> {
				Instant last = jobs.lastIncremental(i.getId());
				return last == null || last.isBefore(now.minus(RETRY_PENDING));
			})
			.filter(i -> !service.importing(i))
			.map(i -> new Pending(i, service.pendingRefresh(i)))
			.filter(p -> p.count() > 0)
			.sorted(java.util.Comparator.comparingLong(Pending::count))
			.forEach(p -> {
				try {
					service.startJob(p.integration().getCode(), IntegrationJob.Type.INCREMENTAL, null, false, null);
					log.info("Refresh of {} items of {} started", p.count(), p.integration().getCode());
				}
				catch (ApiException ex) {
					log.info("Refresh of {} skipped: {}", p.integration().getCode(), ex.getMessage());
				}
			});
	}

	@Scheduled(fixedDelayString = "${hobbycenter.integration.scheduler-delay:60s}", initialDelayString = "60s")
	public void tick() {
		// Una sola instancia a la vez (ADR-054)
		ClusterLock.exclusively("integration.scheduler", java.time.Duration.ofMinutes(5), () -> {
			Instant now = clock.instant();
			jobs.failInterrupted(now, now.minus(STALE));
			refreshPending(now);
			for (Integration integration : integrations.findAll()) {
				try {
					if (service.resumeInterrupted(integration)) {
						log.info("Interrupted import of {} resumed", integration.getCode());
					}
				}
				catch (ApiException ex) {
					log.info("Import of {} not resumed yet: {}", integration.getCode(), ex.getMessage());
				}
				String cron = integration.getScheduleCron();
				if (cron == null || !integration.isActive() || !service.credentialsReady(integration)) {
					continue;
				}
				if (isDue(cron, jobs.lastIncremental(integration.getId()), now)) {
					try {
						service.startJob(integration.getCode(), IntegrationJob.Type.INCREMENTAL, null, false, null);
						log.info("Scheduled incremental sync of {} started", integration.getCode());
					}
					catch (ApiException ex) {
						log.info("Scheduled sync of {} skipped: {}", integration.getCode(), ex.getMessage());
					}
				}
			}
		});
	}

	/** Si ya toca, contando desde la última vez; sin ninguna, no se recuperan ejecuciones perdidas. */
	static boolean isDue(String cron, Instant last, Instant now) {
		if (!CronExpression.isValidExpression(cron)) {
			return false;
		}
		Instant previous = last != null ? last : now.minus(FIRST_RUN_WINDOW);
		ZonedDateTime next = CronExpression.parse(cron).next(previous.atZone(ZONE));
		return next != null && !next.toInstant().isAfter(now);
	}

}
