package com.hobbycenter.collection.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.CollectionDtos.ListAddedView;
import com.hobbycenter.collection.internal.CollectionDtos.ListDetailView;
import com.hobbycenter.collection.internal.CollectionDtos.ListItemRequest;
import com.hobbycenter.collection.internal.CollectionDtos.ListOrderRequest;
import com.hobbycenter.collection.internal.CollectionDtos.ListPersonView;
import com.hobbycenter.collection.internal.CollectionDtos.ListRequest;
import com.hobbycenter.collection.internal.CollectionDtos.ListShareRequest;
import com.hobbycenter.collection.internal.CollectionDtos.ListSummaryView;
import com.hobbycenter.shared.security.CurrentUser;

import jakarta.validation.Valid;

/** Listas personalizadas. */
@RestController
@RequestMapping("/api/v1")
class ListsController {

	private final ListService service;

	private final ListDiscovery discovery;

	ListsController(ListService service, ListDiscovery discovery) {
		this.service = service;
		this.discovery = discovery;
	}

	/** @param itemId opcional: marca qué listas contienen ese item */
	@GetMapping("/me/lists")
	List<ListSummaryView> listMyLists(@RequestParam(required = false) UUID itemId) {
		return service.myLists(CurrentUser.id(), itemId);
	}

	/** @param from opcional: listas que puedo ver y cuyos items lleva la nueva, en ese orden (ADR-146) */
	@PostMapping("/me/lists")
	@ResponseStatus(HttpStatus.CREATED)
	ListSummaryView createList(@Valid @RequestBody ListRequest request,
			@RequestParam(required = false) List<UUID> from) {
		return service.create(CurrentUser.id(), request, from == null ? List.of() : from);
	}

	/** Añade al final todo lo de otra lista que puedo ver y que aún no estaba. */
	@PostMapping("/me/lists/{id}/from/{sourceId}")
	ListAddedView addFromList(@PathVariable UUID id, @PathVariable UUID sourceId) {
		return service.addFrom(CurrentUser.id(), id, sourceId);
	}

	@PatchMapping("/me/lists/{id}")
	ListSummaryView updateList(@PathVariable UUID id, @Valid @RequestBody ListRequest request) {
		return service.update(CurrentUser.id(), id, request);
	}

	@DeleteMapping("/me/lists/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteList(@PathVariable UUID id) {
		service.delete(CurrentUser.id(), id);
	}

	@PutMapping("/me/lists/{id}/items/{itemId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void addListItem(@PathVariable UUID id, @PathVariable UUID itemId,
			@RequestBody(required = false) ListItemRequest request) {
		service.addItem(CurrentUser.id(), id, itemId, request == null ? null : request.note());
	}

	@DeleteMapping("/me/lists/{id}/items/{itemId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeListItem(@PathVariable UUID id, @PathVariable UUID itemId) {
		service.removeItem(CurrentUser.id(), id, itemId);
	}

	@PutMapping("/me/lists/{id}/order")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void reorderList(@PathVariable UUID id, @Valid @RequestBody ListOrderRequest request) {
		service.reorder(CurrentUser.id(), id, request.itemIds());
	}

	// --- Compartir con personas (ADR-141) ---------------------------------------------------------

	/** Las que otras personas comparten conmigo. */
	@GetMapping("/me/shared-lists")
	List<ListSummaryView> listSharedLists(@RequestParam(required = false) UUID itemId) {
		return service.sharedLists(CurrentUser.id(), itemId);
	}

	/** Quitarme de una lista que me compartieron. */
	@DeleteMapping("/me/shared-lists/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void leaveSharedList(@PathVariable UUID id) {
		service.leave(CurrentUser.id(), id);
	}

	/** Las de otras personas que me he guardado (desde su enlace o su ficha). */
	@GetMapping("/me/saved-lists")
	List<ListSummaryView> listSavedLists(@RequestParam(required = false) UUID itemId) {
		return service.savedLists(CurrentUser.id(), itemId);
	}

	/** Las públicas de la gente que sigo (las últimas cambiadas, hasta 24). */
	@GetMapping("/me/following-lists")
	List<ListSummaryView> listFollowingLists() {
		return service.followingLists(CurrentUser.id());
	}

	/** Listas públicas de otras personas sobre un hobby (y su sección), las más guardadas primero. */
	@GetMapping("/me/discover-lists")
	CollectionDtos.DiscoveredListPage discoverLists(@RequestParam String hobby,
			@RequestParam(required = false) String section, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "24") int size) {
		return discovery.discover(CurrentUser.id(), hobby, section, page, size);
	}

	/** Guardar en Mis listas la lista de otra persona que puedo ver. */
	@PutMapping("/lists/{id}/save")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void saveOthersList(@PathVariable UUID id) {
		service.save(CurrentUser.id(), id);
	}

	@DeleteMapping("/lists/{id}/save")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unsaveOthersList(@PathVariable UUID id) {
		service.unsave(CurrentUser.id(), id);
	}

	@GetMapping("/me/lists/{id}/people")
	List<ListPersonView> listListPeople(@PathVariable UUID id) {
		return service.people(CurrentUser.id(), id);
	}

	/** Comparte la lista con alguien, o cambia lo que puede hacer. */
	@PutMapping("/me/lists/{id}/people/{username}")
	List<ListPersonView> shareList(@PathVariable UUID id, @PathVariable String username,
			@Valid @RequestBody ListShareRequest request) {
		return service.share(CurrentUser.id(), id, username, request.canEdit());
	}

	@DeleteMapping("/me/lists/{id}/people/{username}")
	List<ListPersonView> unshareList(@PathVariable UUID id, @PathVariable String username) {
		return service.unshare(CurrentUser.id(), id, username);
	}

	/** Guarda una copia propia y privada de una lista que puedo ver. */
	@PostMapping("/lists/{id}/copy")
	@ResponseStatus(HttpStatus.CREATED)
	ListSummaryView copyList(@PathVariable UUID id) {
		return service.copy(CurrentUser.id(), id);
	}

	/** Lista pública (o privada, para su dueño y para quien la tenga compartida). */
	@GetMapping("/lists/{id}")
	ListDetailView getList(@PathVariable UUID id) {
		return service.detail(id, CurrentUser.idIfPresent());
	}

	@GetMapping("/users/{username}/lists")
	List<ListSummaryView> listUserLists(@PathVariable String username) {
		return service.userLists(username, CurrentUser.idIfPresent());
	}

}
