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
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Añadir items escaneando: candidatos por código de barras o por texto reconocido (ADR-059). */
@RestController
@RequestMapping("/api/v1")
class ItemScanController {

	private final ItemScanService service;

	private final ItemAiService ai;

	ItemScanController(ItemScanService service, ItemAiService ai) {
		this.service = service;
		this.ai = ai;
	}

	record ItemSuggestionRequest(@NotBlank String hobby, @NotBlank String type, @NotBlank @Size(max = 200) String title,
			@Size(max = 4000) String description) {
	}

	/** @param attributes valores propuestos y válidos para el schema; @param description descripción breve */
	record ItemAiSuggestionView(@Schema(requiredMode = REQUIRED) java.util.Map<String, Object> attributes,
			String description) {
	}

	/** Autocompletar la ficha al proponer un item (IA, solo Premium: {@code ai.assist}; ADR-062). */
	@PostMapping("/items/ai/suggest")
	ItemAiSuggestionView suggestItemAttributes(@Valid @RequestBody ItemSuggestionRequest r) {
		ItemAiService.Suggestion s = ai.suggest(com.hobbycenter.shared.security.CurrentUser.id(), r.hobby(), r.type(),
				r.title(), r.description());
		return new ItemAiSuggestionView(s.attributes(), s.description());
	}

	/** Posibles duplicados de un item (mismo tipo, título parecido), para la revisión de propuestas. */
	@GetMapping("/admin/items/{id}/similar")
	@PreAuthorize("hasAuthority('content.item.moderate') or hasAuthority('content.item.write')")
	List<ItemCardView> listSimilarItems(@PathVariable UUID id) {
		return service.similar(id);
	}

	/** @param text el nombre (o todo lo leído); @param footer el pie: colección, número y año */
	/** @param picture huella del dibujo de la foto en base64 (ADR-159, {@code card-picture.ts}); la foto no se manda */
	record ScanTextRequest(@NotBlank String hobby, @Size(max = 2000) String text, @Size(max = 60) String section,
			@Size(max = 1000) String footer, @Size(max = 20000) String picture) {
	}

	/** Lo entendido del pie de la carta; null lo que no se reconoce. */
	record ScanReadingView(String setCode, String number, Integer total, Integer year, String passcode) {
	}

	/** @param exactItemId el item que es esa misma impresión (colección y número); null si no está o no se sabe;
	 * @param nameFound el primer resultado se llama como lo leído
	 * @param seen el dibujo de la foto es el de {@code exactItemId} con seguridad (ADR-159)
	 * @param sameArt el dibujo se conoce con seguridad pero lo llevan varias cartas (reediciones) y no se sabe cuál:
	 * la primera es una de ellas (ADR-214) */
	record ScanTextView(@Schema(requiredMode = REQUIRED) List<ItemCardView> items, UUID exactItemId,
			@Schema(requiredMode = REQUIRED) ScanReadingView reading,
			@Schema(requiredMode = REQUIRED) boolean nameFound, @Schema(requiredMode = REQUIRED) boolean seen,
			@Schema(requiredMode = REQUIRED) boolean sameArt) {
	}

	record ItemCodeRequest(@Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 20) String code) {
	}

	/** Items publicados del hobby con ese código de barras (EAN, UPC o ISBN). */
	@GetMapping("/items/scan/code")
	List<ItemCardView> findItemsByCode(@RequestParam String hobby, @RequestParam String code,
			@RequestParam(required = false) String section) {
		return service.byCode(hobby, section, code);
	}

	/** Candidatos para lo leído en una foto: el nombre de una carta y, si se lee, su colección y número (ADR-127). */
	@PostMapping("/items/scan/text")
	ScanTextView findItemsByText(@Valid @RequestBody ScanTextRequest request) {
		CardPicture.Query picture = CardPicture.Query.decode(request.picture());
		if (request.picture() != null && !request.picture().isBlank() && picture == null) {
			throw ApiException.badRequest("validation", "picture: invalid");
		}
		ItemScanService.TextMatches m = service.byText(request.hobby(), request.section(), request.text(), request.footer(),
				picture);
		CardReading r = m.reading();
		return new ScanTextView(m.items(), m.exact(),
				new ScanReadingView(r.setCode(), r.number(), r.total(), r.year(), r.passcode()), m.nameFound(), m.seen(),
				m.sameArt());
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
