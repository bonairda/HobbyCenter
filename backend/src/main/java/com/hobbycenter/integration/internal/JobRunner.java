package com.hobbycenter.integration.internal;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * Ejecuta los jobs de importación, unos pocos a la vez para que un catálogo de horas no deje esperando a
 * los demás. El límite de peticiones se respeta igual: de cada proveedor solo hay uno en marcha.
 */
@Component
class JobRunner implements DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(JobRunner.class);

	private static final int THREADS = 3;

	private final ExecutorService executor = Executors.newFixedThreadPool(THREADS,
			Thread.ofPlatform().name("integration-jobs-", 0).daemon(true).factory());

	void submit(Runnable job) {
		executor.submit(() -> {
			try {
				job.run();
			}
			catch (RuntimeException ex) {
				log.error("Integration job failed", ex);
			}
		});
	}

	@Override
	public void destroy() throws InterruptedException {
		executor.shutdownNow();
		executor.awaitTermination(10, TimeUnit.SECONDS);
	}

}
