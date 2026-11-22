package com.hobbycenter.news.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Importación programada: cada minuto importa las fuentes a las que les toca según su
 * intervalo, y cada noche borra las noticias que superan la retención. Pensado para una
 * sola instancia (como el resto de jobs; ver deuda en la bitácora).
 */
@Component
class NewsScheduler {

	private static final Logger log = LoggerFactory.getLogger(NewsScheduler.class);

	private final NewsService service;

	NewsScheduler(NewsService service) {
		this.service = service;
	}

	@Scheduled(fixedDelayString = "${hobbycenter.news.scheduler-delay:60s}", initialDelayString = "${hobbycenter.news.scheduler-initial-delay:90s}")
	public void tick() {
		try {
			service.fetchDue();
		}
		catch (RuntimeException ex) {
			log.warn("News import tick failed", ex);
		}
	}

	@Scheduled(cron = "0 40 3 * * *", zone = "UTC")
	public void purge() {
		int n = service.purge();
		if (n > 0) {
			log.info("{} old news deleted", n);
		}
	}

}
