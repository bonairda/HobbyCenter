package com.hobbycenter.integration.internal;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * Ejecuta los jobs de importación de uno en uno, en un hilo propio: así se respeta el
 * límite de peticiones del proveedor aunque se encolen varios.
 */
@Component
class JobRunner implements DisposableBean {

	private static final Logger log = LoggerFactory.getLogger(JobRunner.class);

	private final ExecutorService executor = Executors
		.newSingleThreadExecutor(Thread.ofPlatform().name("integration-jobs").daemon(true).factory());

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
