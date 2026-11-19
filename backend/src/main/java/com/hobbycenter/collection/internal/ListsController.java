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

import com.hobbycenter.collection.internal.CollectionDtos.ListDetailView;
import com.hobbycenter.collection.internal.CollectionDtos.ListItemRequest;
import com.hobbycenter.collection.internal.CollectionDtos.ListOrderRequest;
import com.hobbycenter.collection.internal.CollectionDtos.ListRequest;
import com.hobbycenter.collection.internal.CollectionDtos.ListSummaryView;
import com.hobbycenter.shared.security.CurrentUser;

import jakarta.validation.Valid;

/** Listas personalizadas. */
@RestController
@RequestMapping("/api/v1")
class ListsController {

	private final ListService service;

	ListsController(ListService service) {
		this.service = service;
	}

	/** @param itemId opcional: marca qué listas contienen ese item */
	@GetMapping("/me/lists")
	List<ListSummaryView> listMyLists(@RequestParam(required = false) UUID itemId) {
		return service.myLists(CurrentUser.id(), itemId);
	}

	@PostMapping("/me/lists")
	@ResponseStatus(HttpStatus.CREATED)
	ListSummaryView createList(@Valid @RequestBody ListRequest request) {
		return service.create(CurrentUser.id(), request);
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

	/** Lista pública (o privada para su dueño). */
	@GetMapping("/lists/{id}")
	ListDetailView getList(@PathVariable UUID id) {
		return service.detail(id, CurrentUser.idIfPresent());
	}

	@GetMapping("/users/{username}/lists")
	List<ListSummaryView> listUserLists(@PathVariable String username) {
		return service.userLists(username, CurrentUser.idIfPresent());
	}

}
