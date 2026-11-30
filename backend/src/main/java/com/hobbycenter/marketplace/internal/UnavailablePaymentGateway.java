package com.hobbycenter.marketplace.internal;

import java.util.UUID;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hobbycenter.shared.web.ApiException;

/**
 * Pasarela por defecto del pago protegido: no hay ninguna configurada (ADR-106). Cualquier intento
 * de cobrar responde que el pago protegido no está disponible.
 */
class UnavailablePaymentGateway implements PaymentGateway {

	@Override
	public String provider() {
		return "NONE";
	}

	@Override
	public boolean available() {
		return false;
	}

	@Override
	public Charge charge(UUID paymentId, long amountCents, long feeCents, String currency, String returnUrl) {
		throw unavailable();
	}

	@Override
	public String release(String providerPaymentId, String sellerAccountId, long amountCents, String currency) {
		throw unavailable();
	}

	@Override
	public void refund(String providerPaymentId) {
		throw unavailable();
	}

	private static ApiException unavailable() {
		return ApiException.conflict("protected-payments-disabled", "Protected payments are not available");
	}

	/** Se registra solo si nadie aporta otra pasarela (la de Stripe Connect, cuando exista). */
	@Configuration(proxyBeanMethods = false)
	static class Registration {

		@Bean
		@ConditionalOnMissingBean(PaymentGateway.class)
		PaymentGateway unavailablePaymentGateway() {
			return new UnavailablePaymentGateway();
		}

	}

}
