package com.hobbycenter.collection.internal;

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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.CopyService.CopyRequest;
import com.hobbycenter.collection.internal.CopyService.CopyView;
import com.hobbycenter.shared.security.CurrentUser;

/** Fichas de las copias de un item que se tiene (ADR-248). */
@RestController
@RequestMapping("/api/v1/me/items/{itemId}/copies")
class CopiesController {

	private final CopyService service;

	CopiesController(CopyService service) {
		this.service = service;
	}

	@GetMapping
	List<CopyView> listItemCopies(@PathVariable UUID itemId) {
		return service.list(CurrentUser.id(), itemId);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	CopyView createItemCopy(@PathVariable UUID itemId, @RequestBody CopyRequest r) {
		return service.create(CurrentUser.id(), itemId, r);
	}

	@PutMapping("/{id}")
	CopyView updateItemCopy(@PathVariable UUID itemId, @PathVariable UUID id, @RequestBody CopyRequest r) {
		return service.update(CurrentUser.id(), id, r);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteItemCopy(@PathVariable UUID itemId, @PathVariable UUID id) {
		service.delete(CurrentUser.id(), id);
	}

}
