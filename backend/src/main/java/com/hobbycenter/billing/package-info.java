/**
 * Billing: suscripción Premium con Stripe (Checkout, Customer Portal y webhooks; ver
 * Documentacion/03-dominios-ddd.md#transversales, ADR-011 y ADR-052). Solo integra el
 * proveedor de pagos: el plan activo y lo que da lo decide Entitlements, al que Billing
 * avisa con {@link com.hobbycenter.entitlements.EntitlementService#changePlan}. Depende de
 * Entitlements e Identity (email del usuario). API pública: los eventos de
 * {@link com.hobbycenter.billing.BillingEvents} (avisos de Notification).
 */
@ApplicationModule(displayName = "Billing")
package com.hobbycenter.billing;

import org.springframework.modulith.ApplicationModule;
