package com.hobbycenter.billing.internal;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración de Stripe. Sin {@code secretKey} los pagos quedan desactivados (la página
 * Premium lo indica) y el resto de la aplicación funciona igual.
 * @param secretKey clave secreta de la API ({@code sk_test_…} en pruebas)
 * @param webhookSecret secreto de firma del endpoint de webhooks ({@code whsec_…})
 * @param priceMonthly id del precio mensual ({@code price_…})
 * @param priceYearly id del precio anual
 * @param shopPriceMonthly id del precio mensual de «Tienda Pro» (ADR-077)
 * @param shopPriceYearly id del precio anual de «Tienda Pro»
 * @param trialDays días de prueba gratuita (una vez por usuario; 0 = sin prueba)
 * @param automaticTax cálculo de impuestos de Stripe Tax (IVA por país)
 * @param frontendUrl web a la que vuelve el usuario desde Stripe
 */
@ConfigurationProperties("hobbycenter.billing")
record BillingProperties(String secretKey, String webhookSecret, String priceMonthly, String priceYearly,
		String shopPriceMonthly, String shopPriceYearly,
		@DefaultValue("https://api.stripe.com") String apiUrl, @DefaultValue("14") int trialDays,
		@DefaultValue("true") boolean automaticTax, @DefaultValue("http://localhost:4200") String frontendUrl,
		@DefaultValue("20s") Duration timeout, @DefaultValue("5m") Duration signatureTolerance) {

	boolean enabled() {
		return secretKey != null && !secretKey.isBlank();
	}

}
