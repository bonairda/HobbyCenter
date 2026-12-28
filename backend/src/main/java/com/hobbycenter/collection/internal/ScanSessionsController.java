package com.hobbycenter.collection.internal;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.ScanSessionService.ScanSessionDetail;
import com.hobbycenter.collection.internal.ScanSessionService.ScanSessionEdit;
import com.hobbycenter.collection.internal.ScanSessionService.ScanSessionPage;
import com.hobbycenter.collection.internal.ScanSessionService.ScanSessionView;
import com.hobbycenter.shared.security.CurrentUser;

import jakarta.validation.Valid;

/** Historial de escaneos y sobres abiertos (ADR-357). */
@RestController
@RequestMapping("/api/v1/me/scan-sessions")
class ScanSessionsController {

	private final ScanSessionService service;

	ScanSessionsController(ScanSessionService service) {
		this.service = service;
	}

	@GetMapping
	ScanSessionPage listScanSessions(@RequestParam String hobby, @RequestParam(required = false) String section,
			@RequestParam(defaultValue = "0") int page) {
		return service.list(CurrentUser.id(), hobby, section, page);
	}

	@GetMapping("/{id}")
	ScanSessionDetail getScanSession(@PathVariable UUID id) {
		return service.get(CurrentUser.id(), id);
	}

	/** Su nombre y lo que costaron los sobres. */
	@PutMapping("/{id}")
	ScanSessionView editScanSession(@PathVariable UUID id, @Valid @RequestBody ScanSessionEdit request) {
		return service.edit(CurrentUser.id(), id, request);
	}

	/** Borra el recuerdo; las cartas siguen en la colección. */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteScanSession(@PathVariable UUID id) {
		service.delete(CurrentUser.id(), id);
	}

}
