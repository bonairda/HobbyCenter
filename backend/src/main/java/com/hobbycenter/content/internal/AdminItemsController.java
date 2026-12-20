package com.hobbycenter.content.internal;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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

import com.hobbycenter.content.internal.ItemDtos.CreateItemRequest;
import com.hobbycenter.content.internal.ItemDtos.CreateRelationRequest;
import com.hobbycenter.content.internal.ItemDtos.ItemCardView;
import com.hobbycenter.content.internal.ItemDtos.ItemDetailView;
import com.hobbycenter.content.internal.ItemDtos.ItemRelationView;
import com.hobbycenter.content.internal.ItemDtos.MergeItemRequest;
import com.hobbycenter.content.internal.ItemDtos.PendingCountView;
import com.hobbycenter.content.internal.ItemDtos.RejectItemRequest;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

import jakarta.validation.Valid;

/** Gestión del catálogo y cola de moderación de propuestas. */
@RestController
@RequestMapping("/api/v1/admin")
class AdminItemsController {

	private final ItemService service;

	private final com.hobbycenter.content.ItemCatalog catalog;

	AdminItemsController(ItemService service, com.hobbycenter.content.ItemCatalog catalog) {
		this.service = service;
		this.catalog = catalog;
	}

	@GetMapping("/items")
	@PreAuthorize("hasAuthority('content.item.write') or hasAuthority('content.item.moderate')")
	PageResponse<ItemCardView> listAdminItems(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section, @RequestParam(required = false) String type,
			@RequestParam(required = false) String q, @RequestParam(required = false) List<Item.Status> status, @RequestParam(required = false) String sort,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "24") int size) {
		Set<Item.Status> statuses = status == null || status.isEmpty() ? Set.of() : EnumSet.copyOf(status);
		return service.adminSearch(hobby, section, type, q, statuses, sort == null ? "createdAt,desc" : sort, page, size);
	}

	/** Propuestas pendientes, las más antiguas primero. */
	@GetMapping("/items/pending")
	@PreAuthorize("hasAuthority('content.item.moderate')")
	PageResponse<ItemCardView> listPendingItems(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "24") int size) {
		return service.adminSearch(hobby, section, null, null, Set.of(Item.Status.PENDING_REVIEW), null, page, size);
	}

	/** Cuántas propuestas esperan en cada hobby y, si se divide, en cada sección (ADR-192). */
	@GetMapping("/items/pending/counts")
	@PreAuthorize("hasAuthority('content.item.moderate')")
	List<PendingCountView> countPendingItems() {
		return service.pendingCounts();
	}

	@PostMapping("/items")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('content.item.write')")
	ItemDetailView createPublishedItem(@Valid @RequestBody CreateItemRequest request) {
		return service.createPublished(request);
	}

	@PostMapping("/items/{id}/publish")
	@PreAuthorize("hasAuthority('content.item.moderate')")
	ItemDetailView publishItem(@PathVariable UUID id) {
		return service.publish(id);
	}

	@PostMapping("/items/{id}/reject")
	@PreAuthorize("hasAuthority('content.item.moderate')")
	ItemDetailView rejectItem(@PathVariable UUID id, @RequestBody(required = false) RejectItemRequest request) {
		return service.reject(id, request == null ? null : request.reason());
	}

	enum BulkItemAction {
		PUBLISH, REJECT, HIDE
	}

	/** @param reason motivo del rechazo o de la retirada (opcional) */
	record BulkItemsRequest(@jakarta.validation.constraints.NotNull java.util.List<UUID> ids,
			@jakarta.validation.constraints.NotNull BulkItemAction action, String reason) {
	}

	/**
	 * Varios items a la vez (ADR-088): publicar propuestas o rechazadas, rechazar propuestas o
	 * retirar del catálogo items publicados.
	 */
	@PostMapping("/items/bulk")
	@PreAuthorize("hasAuthority('content.item.moderate')")
	java.util.List<com.hobbycenter.shared.web.Bulk.BulkOutcome> bulkUpdateItems(@Valid @RequestBody BulkItemsRequest r) {
		UUID moderator = com.hobbycenter.shared.security.CurrentUser.id();
		return com.hobbycenter.shared.web.Bulk.run(r.ids(), id -> {
			switch (r.action()) {
				case PUBLISH -> service.publish(id);
				case REJECT -> service.reject(id, r.reason());
				case HIDE -> {
					if (!catalog.hide(id, r.reason(), moderator)) {
						throw ApiException.unprocessable("invalid-status", "Only published or pending items can be hidden");
					}
				}
			}
		});
	}

	@PostMapping("/items/{id}/merge")
	@PreAuthorize("hasAuthority('content.item.moderate')")
	ItemDetailView mergeItem(@PathVariable UUID id, @Valid @RequestBody MergeItemRequest request) {
		return service.merge(id, request.targetId());
	}

	/** Esta carta es la portada de su expansión (ADR-173). */
	@PutMapping("/items/{id}/set-cover")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('content.item.write')")
	void chooseSetCover(@PathVariable UUID id) {
		service.chooseSetCover(id);
	}

	/** La expansión de esta carta vuelve a la portada automática: su carta más cara. */
	@DeleteMapping("/items/{id}/set-cover")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('content.item.write')")
	void clearSetCover(@PathVariable UUID id) {
		service.clearSetCover(id);
	}

	@PostMapping("/items/{id}/relations")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('content.item.write')")
	ItemRelationView createItemRelation(@PathVariable UUID id, @Valid @RequestBody CreateRelationRequest request) {
		return service.addRelation(id, request.targetId(), request.type());
	}

	@DeleteMapping("/item-relations/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('content.item.write')")
	void deleteItemRelation(@PathVariable UUID id) {
		service.removeRelation(id);
	}

}
