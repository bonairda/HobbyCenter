package com.hobbycenter.content.internal;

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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.content.ItemCatalog.EditionSummary;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Ediciones y variantes de un item (ADR-099). */
@RestController
@RequestMapping("/api/v1")
class EditionsController {

	private final EditionService editions;

	EditionsController(EditionService editions) {
		this.editions = editions;
	}

	record EditionView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) UUID itemId,
			@Schema(requiredMode = REQUIRED) String label, Integer year, String language, String format, String finish,
			String code) {

		static EditionView of(EditionSummary e) {
			return new EditionView(e.id(), e.itemId(), e.label(), e.year(), e.language(), e.format(), e.finish(),
					e.code());
		}

	}

	/** @param finish acabado o variante: «foil», «firmada», «edición limitada»… */
	record EditionRequest(String label, Integer year, String language, String format, String finish, String code) {

		EditionService.EditionData data() {
			return new EditionService.EditionData(label, year, language, format, finish, code);
		}

	}

	@GetMapping("/items/{id}/editions")
	List<EditionView> listItemEditions(@PathVariable UUID id) {
		return editions.list(id).stream().map(EditionView::of).toList();
	}

	@PostMapping("/items/{id}/editions")
	@ResponseStatus(HttpStatus.CREATED)
	EditionView createItemEdition(@PathVariable UUID id, @RequestBody EditionRequest r) {
		return EditionView.of(editions.create(id, CurrentUser.id(), r.data()));
	}

	@PutMapping("/editions/{id}")
	EditionView updateItemEdition(@PathVariable UUID id, @RequestBody EditionRequest r) {
		return EditionView.of(editions.update(id, CurrentUser.id(), r.data()));
	}

	@DeleteMapping("/editions/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteItemEdition(@PathVariable UUID id) {
		editions.delete(id, CurrentUser.id());
	}

}
