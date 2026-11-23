package com.hobbycenter.integration.internal;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.web.ApiException;

/**
 * Sincronización incremental programada: cada minuto revisa el {@code schedule_cron}
 * (UTC) de las integraciones activas y lanza un job INCREMENTAL cuando toca. Al
 * arrancar marca como fallidos los jobs que quedaron a medias. Pensado para una sola
 * instancia (ver deuda en la bitácora).
 */
@Component
class IntegrationScheduler {

	private static final Logger log = LoggerFactory.getLogger(IntegrationScheduler.class);

	private final IntegrationRepository integrations;

	private final IntegrationJobRepository jobs;

	private final IntegrationService service;

	private final Clock clock;

	/** Última comprobación por integración; al arrancar no se recuperan ejecuciones perdidas. */
	private final Map<UUID, Instant> lastCheck = new ConcurrentHashMap<>();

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
		int n = jobs.failInterrupted(clock.instant());
		if (n > 0) {
			log.warn("{} integration job(s) were interrupted by a restart", n);
		}
	}

	@Scheduled(fixedDelayString = "${hobbycenter.integration.scheduler-delay:60s}", initialDelayString = "60s")
	public void tick() {
		Instant now = clock.instant();
		for (Integration integration : integrations.findAll()) {
			Instant previous = lastCheck.put(integration.getId(), now);
			String cron = integration.getScheduleCron();
			if (previous == null || cron == null || !integration.isActive() || !service.credentialsReady(integration)
					|| !CronExpression.isValidExpression(cron)) {
				continue;
			}
			ZonedDateTime next = CronExpression.parse(cron).next(previous.atZone(ZoneOffset.UTC));
			if (next != null && !next.toInstant().isAfter(now)) {
				try {
					service.startJob(integration.getCode(), IntegrationJob.Type.INCREMENTAL, null, null);
					log.info("Scheduled incremental sync of {} started", integration.getCode());
				}
				catch (ApiException ex) {
					log.info("Scheduled sync of {} skipped: {}", integration.getCode(), ex.getMessage());
				}
			}
		}
	}

}
