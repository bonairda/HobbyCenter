package com.hobbycenter.billing.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.billing.internal.BillingService.SubscriptionView;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Suscripción Premium (ADR-052). El webhook de Stripe no lleva sesión: se valida su firma. */
@RestController
@RequestMapping("/api/v1")
class BillingController {

	private final BillingService service;

	BillingController(BillingService service) {
		this.service = service;
	}

	@GetMapping("/me/subscription")
	SubscriptionView getMySubscription() {
		return service.view(CurrentUser.id());
	}

	/**
	 * @param interval {@code month} o {@code year}
	 * @param plan {@code PREMIUM} (por defecto) o {@code SHOP_PRO}
	 */
	record CheckoutRequest(String interval, String plan) {
	}

	/** URL de Stripe a la que redirigir al usuario. */
	record RedirectView(@Schema(requiredMode = REQUIRED) String url) {
	}

	@PostMapping("/me/subscription/checkout")
	RedirectView startCheckout(@RequestBody CheckoutRequest request) {
		return new RedirectView(service.checkout(CurrentUser.id(), request.interval(), request.plan()));
	}

	@PostMapping("/me/subscription/portal")
	RedirectView openBillingPortal() {
		return new RedirectView(service.portal(CurrentUser.id()));
	}

	/** Suscripciones de Stripe (más recientes primero), con recuento por estado. */
	@GetMapping("/admin/subscriptions")
	@PreAuthorize("hasAuthority('admin.billing.read')")
	BillingService.AdminSubscriptionsView listSubscriptions(@RequestParam(required = false) String status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
		return service.adminList(status, page, size);
	}

	@PostMapping("/webhooks/billing")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void receiveStripeWebhook(@RequestBody String payload,
			@RequestHeader(value = "Stripe-Signature", required = false) String signature) {
		service.webhook(payload, signature);
	}

}
