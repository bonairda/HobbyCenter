package com.hobbycenter.marketplace.internal;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Pago protegido en el mercado (ADR-106). Está preparado pero desactivado: HobbyCenter todavía no
 * gestiona cobros entre personas. Para activarlo hace falta Stripe Connect en la cuenta de Stripe, una
 * implementación de {@link PaymentGateway} que lo use y {@code enabled = true}.
 * @param enabled interruptor general (false por defecto)
 * @param feePercent comisión de la plataforma sobre el importe (0-20 %)
 * @param hold días que se retiene el pago desde el envío si el comprador no confirma la recepción
 */
@ConfigurationProperties("hobbycenter.marketplace.protected-payments")
record ProtectedPaymentsProperties(@DefaultValue("false") boolean enabled, @DefaultValue("5") int feePercent,
		@DefaultValue("14d") Duration hold) {

	ProtectedPaymentsProperties {
		if (feePercent < 0 || feePercent > 20) {
			throw new IllegalArgumentException("feePercent: 0-20");
		}
	}

}
