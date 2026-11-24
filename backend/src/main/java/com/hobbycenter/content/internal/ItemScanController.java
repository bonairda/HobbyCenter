package com.hobbycenter.content.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.content.internal.ItemDtos.ItemCardView;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Añadir items escaneando: candidatos por código de barras o por texto reconocido (ADR-059). */
@RestController
@RequestMapping("/api/v1")
class ItemScanController {

	private final ItemScanService service;

	ItemScanController(ItemScanService service) {
		this.service = service;
	}

	record ScanTextRequest(@NotBlank String hobby, @NotBlank @Size(max = 2000) String text) {
	}

	record ItemCodeRequest(@Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 20) String code) {
	}

	/** Items publicados del hobby con ese código de barras (EAN, UPC o ISBN). */
	@GetMapping("/items/scan/code")
	List<ItemCardView> findItemsByCode(@RequestParam String hobby, @RequestParam String code) {
		return service.byCode(hobby, code);
	}

	/** Candidatos para el texto reconocido en una foto (p.ej. el nombre de una carta). */
	@PostMapping("/items/scan/text")
	List<ItemCardView> findItemsByText(@Valid @RequestBody ScanTextRequest request) {
		return service.byText(request.hobby(), request.text());
	}

	/** Recuerda que el código escaneado es de este item (confirmado por el usuario). */
	@PostMapping("/items/{id}/codes")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void addItemCode(@PathVariable UUID id, @Valid @RequestBody ItemCodeRequest request) {
		service.addCode(id, request.code());
	}

	@GetMapping("/items/{id}/codes")
	@PreAuthorize("hasAuthority('content.item.write')")
	List<String> listItemCodes(@PathVariable UUID id) {
		return service.codes(id);
	}

	@DeleteMapping("/items/{id}/codes/{code}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('content.item.write')")
	void removeItemCode(@PathVariable UUID id, @PathVariable String code) {
		service.removeCode(id, code);
	}

}
