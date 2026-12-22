package com.hobbycenter.collection.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.CardScanService.CardScanChange;
import com.hobbycenter.collection.internal.CardScanService.CardScanRequest;
import com.hobbycenter.collection.internal.CardScanService.CardScanReview;
import com.hobbycenter.collection.internal.CardScanService.CardScanView;
import com.hobbycenter.collection.internal.CardScanService.PendingScansView;
import com.hobbycenter.shared.security.CurrentUser;

import jakarta.validation.Valid;

/** Cartas añadidas con el escáner, por revisar (ADR-214). */
@RestController
@RequestMapping("/api/v1/me/scans")
class CardScansController {

	private final CardScanService service;

	CardScansController(CardScanService service) {
		this.service = service;
	}

	/** Añade a la colección una copia de la carta leída; sin {@code itemId}, la guarda para elegir cuál es. */
	@PostMapping
	CardScanView addCardScan(@Valid @RequestBody CardScanRequest request) {
		return service.add(CurrentUser.id(), request);
	}

	@GetMapping
	List<CardScanView> listCardScans(@RequestParam String hobby, @RequestParam(required = false) String section) {
		return service.pending(CurrentUser.id(), hobby, section);
	}

	@GetMapping("/count")
	PendingScansView countCardScans(@RequestParam String hobby, @RequestParam(required = false) String section) {
		return service.countPending(CurrentUser.id(), hobby, section);
	}

	/** Corrige varias a la vez: idioma, estado o, de una en una, qué carta es. */
	@PatchMapping
	List<CardScanView> changeCardScans(@Valid @RequestBody CardScanChange request) {
		return service.change(CurrentUser.id(), request);
	}

	@PostMapping("/reviewed")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void reviewCardScans(@Valid @RequestBody CardScanReview request) {
		service.review(CurrentUser.id(), request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void undoCardScan(@PathVariable UUID id) {
		service.undo(CurrentUser.id(), id);
	}

}
