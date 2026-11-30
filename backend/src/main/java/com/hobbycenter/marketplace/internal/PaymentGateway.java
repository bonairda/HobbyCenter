package com.hobbycenter.marketplace.internal;

import java.util.UUID;

/**
 * Pasarela del pago protegido (ADR-106). La única implementación ahora es
 * {@link UnavailablePaymentGateway}; la de Stripe Connect se añadirá al activar el pago protegido:
 * <ul>
 * <li>{@code charge}: PaymentIntent (o Checkout Session) en la cuenta de la plataforma con
 * {@code transfer_group} = id del pago y la comisión aparte;</li>
 * <li>{@code release}: Transfer a la cuenta Express del vendedor por el importe menos la comisión;</li>
 * <li>{@code refund}: Refund del PaymentIntent.</li>
 * </ul>
 * El paso a «retenido» llega por webhook ({@code payment_intent.succeeded}) y llama a
 * {@link ProtectedPaymentService#markPaid}.
 */
interface PaymentGateway {

	/** @param checkoutUrl página de la pasarela donde paga el comprador */
	record Charge(String providerPaymentId, String checkoutUrl) {
	}

	/** Nombre de la pasarela (se guarda con cada pago). */
	String provider();

	/** ¿Está configurada y lista para cobrar? */
	boolean available();

	Charge charge(UUID paymentId, long amountCents, long feeCents, String currency, String returnUrl);

	/** Entrega al vendedor lo retenido (menos la comisión). @return id de la transferencia */
	String release(String providerPaymentId, String sellerAccountId, long amountCents, String currency);

	void refund(String providerPaymentId);

}
