package com.hobbycenter.billing;

import java.time.Instant;
import java.util.UUID;

/** Eventos de la suscripción Premium (los consume Notification). */
public final class BillingEvents {

	private BillingEvents() {
	}

	/**
	 * Empieza Premium (nueva suscripción o vuelve tras terminar).
	 * @param trialEnd fin de la prueba gratuita; null si no hay prueba
	 */
	public record PremiumStarted(UUID userId, Instant trialEnd) {
	}

	/** Stripe avisa de que la prueba termina pronto (unos 3 días antes). */
	public record PremiumTrialEnding(UUID userId, Instant trialEnd) {
	}

	/** Un cobro ha fallado; Stripe lo reintentará y se mantiene Premium mientras tanto. */
	public record PremiumPaymentFailed(UUID userId) {
	}

	/** La suscripción terminó (cancelada o impagada) y el usuario vuelve al plan gratuito. */
	public record PremiumEnded(UUID userId) {
	}

}
