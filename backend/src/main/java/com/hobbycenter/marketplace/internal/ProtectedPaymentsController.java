package com.hobbycenter.marketplace.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Pago protegido del mercado (ADR-106), preparado y DESACTIVADO: la configuración dice que no está
 * disponible y empezar un pago responde 409 {@code protected-payments-disabled}.
 */
@RestController
@RequestMapping("/api/v1")
class ProtectedPaymentsController {

	private final ProtectedPaymentService payments;

	ProtectedPaymentsController(ProtectedPaymentService payments) {
		this.payments = payments;
	}

	/** @param holdDays días de retención desde el envío si el comprador no confirma */
	record ProtectedPaymentsConfigView(@Schema(requiredMode = REQUIRED) boolean enabled,
			@Schema(requiredMode = REQUIRED) int feePercent, @Schema(requiredMode = REQUIRED) int holdDays) {
	}

	/**
	 * @param status REQUIRES_PAYMENT, HELD, DISPUTED, RELEASED, REFUNDED, CANCELLED o FAILED
	 * @param checkoutUrl solo al empezar: adónde ir a pagar
	 */
	record ProtectedPaymentView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String status,
			@Schema(requiredMode = REQUIRED) long amountCents, @Schema(requiredMode = REQUIRED) long feeCents,
			@Schema(requiredMode = REQUIRED) String currency, Instant holdUntil, String checkoutUrl) {
	}

	/** @param returnUrl adónde vuelve el comprador desde la pasarela */
	record StartProtectedPaymentRequest(String returnUrl) {
	}

	/** ¿Se ofrece el pago protegido? (ahora siempre {@code enabled = false}). */
	@GetMapping("/marketplace/protected-payments")
	ProtectedPaymentsConfigView getProtectedPaymentsConfig() {
		ProtectedPaymentService.Config c = payments.config();
		return new ProtectedPaymentsConfigView(c.enabled(), c.feePercent(), c.holdDays());
	}

	/** El comprador paga una transacción acordada (409 {@code protected-payments-disabled} mientras no esté activo). */
	@PostMapping("/marketplace/transactions/{id}/protected-payment")
	ProtectedPaymentView startProtectedPayment(@PathVariable UUID id,
			@RequestBody(required = false) StartProtectedPaymentRequest r) {
		ProtectedPaymentService.Started s = payments.start(CurrentUser.id(), id, r == null ? null : r.returnUrl());
		return view(s.payment(), s.checkoutUrl());
	}

	/** El pago protegido de una transacción, si lo tiene (204 si no). */
	@GetMapping("/marketplace/transactions/{id}/protected-payment")
	ResponseEntity<ProtectedPaymentView> getProtectedPayment(@PathVariable UUID id) {
		return payments.ofTransaction(CurrentUser.id(), id)
			.map(p -> ResponseEntity.ok(view(p, null)))
			.orElseGet(() -> ResponseEntity.noContent().build());
	}

	private static ProtectedPaymentView view(ProtectedPaymentService.Payment p, String checkoutUrl) {
		return new ProtectedPaymentView(p.id(), p.status().name(), p.amountCents(), p.feeCents(), p.currency(),
				p.holdUntil(), checkoutUrl);
	}

}
