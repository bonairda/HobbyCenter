package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.DeckService.DeckCardRequest;
import com.hobbycenter.collection.internal.DeckService.DeckImportView;
import com.hobbycenter.collection.internal.DeckService.DeckRequest;
import com.hobbycenter.collection.internal.DeckService.DeckSummaryView;
import com.hobbycenter.collection.internal.DeckService.DeckView;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Mis mazos (ADR-250). */
@RestController
@RequestMapping("/api/v1/me/decks")
class DecksController {

	private final DeckService service;

	DecksController(DeckService service) {
		this.service = service;
	}

	record DeckTextRequest(@Schema(requiredMode = REQUIRED) String text) {
	}

	record DeckWishView(@Schema(requiredMode = REQUIRED) int added) {
	}

	@GetMapping
	List<DeckSummaryView> listMyDecks(@RequestParam String hobby, @RequestParam(required = false) String section) {
		return service.list(CurrentUser.id(), hobby, section);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	DeckView createDeck(@RequestParam String hobby, @RequestBody DeckRequest r) {
		return service.create(CurrentUser.id(), hobby, r);
	}

	@GetMapping("/{id}")
	DeckView getDeck(@PathVariable UUID id) {
		return service.get(CurrentUser.id(), id);
	}

	@PutMapping("/{id}")
	DeckView updateDeck(@PathVariable UUID id, @RequestBody DeckRequest r) {
		return service.update(CurrentUser.id(), id, r);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteDeck(@PathVariable UUID id) {
		service.delete(CurrentUser.id(), id);
	}

	/** Pone cuántas lleva de una carta en una zona; 0 la quita. */
	@PutMapping("/{id}/cards")
	DeckView setDeckCard(@PathVariable UUID id, @RequestBody DeckCardRequest r) {
		return service.setCard(CurrentUser.id(), id, r);
	}

	/** Añade las cartas de una lista pegada. */
	@PostMapping("/{id}/import")
	DeckImportView importDeckText(@PathVariable UUID id, @RequestBody DeckTextRequest r) {
		return service.importText(CurrentUser.id(), id, r.text());
	}

	/** Pasa a la wishlist las cartas que faltan. */
	@PostMapping("/{id}/wish")
	DeckWishView wishMissingDeckCards(@PathVariable UUID id) {
		return new DeckWishView(service.wishMissing(CurrentUser.id(), id));
	}

}
