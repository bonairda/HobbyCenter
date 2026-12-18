package com.hobbycenter.collection.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.DonationService.DonationDecision;
import com.hobbycenter.collection.internal.DonationService.DonationRequest;
import com.hobbycenter.collection.internal.DonationService.DonationView;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/** Donar a la lista de otra persona algo de la propia colección (ADR-167). */
@RestController
@RequestMapping("/api/v1")
class DonationsController {

	private final DonationService service;

	DonationsController(DonationService service) {
		this.service = service;
	}

	/** Ofrecer algo de mi colección que está en la lista: sale de ella hasta que se reciba o se cancele. */
	@PostMapping("/lists/{id}/donations")
	@ResponseStatus(HttpStatus.CREATED)
	DonationView offerDonation(@PathVariable UUID id, @RequestBody DonationRequest request) {
		if (request == null || request.itemId() == null) {
			throw ApiException.badRequest("validation", "itemId: required");
		}
		return service.offer(CurrentUser.id(), id, request.itemId());
	}

	/** Donaciones de la lista: todas para su dueño, las mías para quien dona. */
	@GetMapping("/lists/{id}/donations")
	List<DonationView> listListDonations(@PathVariable UUID id) {
		return service.ofList(CurrentUser.id(), id);
	}

	/** Las canceladas por quien las recibía en las que tengo que decir si aún tengo el item. */
	@GetMapping("/me/donations/waiting")
	List<DonationView> listDonationsWaitingForMe() {
		return service.waitingForMe(CurrentUser.id());
	}

	/** Quien la recibe confirma que le ha llegado: entra en su colección. */
	@PostMapping("/donations/{id}/received")
	DonationView confirmDonationReceived(@PathVariable UUID id) {
		return service.received(CurrentUser.id(), id);
	}

	/** Cancelar una pendiente; si la cancela quien la da, {@code stillHas} es obligatorio. */
	@PostMapping("/donations/{id}/cancel")
	DonationView cancelDonation(@PathVariable UUID id, @RequestBody(required = false) DonationDecision decision) {
		return service.cancel(CurrentUser.id(), id, decision == null ? null : decision.stillHas());
	}

	/** Tras cancelarla quien la recibía: ¿aún la tengo? Sí vuelve a mi colección; no, se queda fuera. */
	@PostMapping("/donations/{id}/decision")
	DonationView decideDonation(@PathVariable UUID id, @RequestBody DonationDecision decision) {
		if (decision == null || decision.stillHas() == null) {
			throw ApiException.badRequest("validation", "stillHas: required");
		}
		return service.decide(CurrentUser.id(), id, decision.stillHas());
	}

}
