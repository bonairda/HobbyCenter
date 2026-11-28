package com.hobbycenter.shops.internal;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.cluster.ClusterLock;

/** Caducidad de reservas (ADR-078), en una sola instancia a la vez. */
@Component
class ReservationExpiry {

	private static final Logger log = LoggerFactory.getLogger(ReservationExpiry.class);

	private final ReservationService reservations;

	ReservationExpiry(ReservationService reservations) {
		this.reservations = reservations;
	}

	@Scheduled(cron = "${hobbycenter.shops.reservation-expiry-cron:0 */15 * * * *}")
	public void run() {
		ClusterLock.exclusively("shops.reservation-expiry", Duration.ofMinutes(5), () -> {
			int n = reservations.expire();
			if (n > 0) {
				log.info("Shop reservations expired: {}", n);
			}
		});
	}

}
