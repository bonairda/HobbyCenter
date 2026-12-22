package com.hobbycenter.content.internal;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.content.internal.ItemDtos.CreateItemRequest;
import com.hobbycenter.content.internal.ItemDtos.FacetView;
import com.hobbycenter.content.internal.ItemDtos.ItemCardView;
import com.hobbycenter.content.internal.ItemDtos.ItemDetailView;
import com.hobbycenter.content.internal.ItemDtos.ItemRelationView;
import com.hobbycenter.content.internal.ItemDtos.ItemSuggestionView;
import com.hobbycenter.content.internal.ItemDtos.UpdateItemRequest;
import com.hobbycenter.entitlements.RequiresFeature;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.Valid;

/** Catálogo público, propuestas de items y edición por su autor. */
@RestController
@RequestMapping("/api/v1")
class ItemsController {

	private final ItemService service;

	ItemsController(ItemService service) {
		this.service = service;
	}

	/** Un solo «attr» no se parte por sus comas: hay valores que las llevan («Bandai Co., Ltd.»). */
	@org.springframework.web.bind.annotation.InitBinder
	void keepCommas(org.springframework.web.bind.WebDataBinder binder) {
		binder.registerCustomEditor(List.class,
				new org.springframework.beans.propertyeditors.CustomCollectionEditor(List.class));
	}

	/**
	 * Búsqueda y filtrado de items publicados.
	 * @param attr filtros de atributos {@code filterable} (requieren {@code type}):
	 * {@code clave:v1|v2} o {@code clave:min..max}
	 * @param sort {@code relevance}, {@code title}, {@code releaseDate}, {@code createdAt} o
	 * {@code rating} (nota media de las reseñas; {@code rating,desc} para la mejor primero), con
	 * {@code ,desc} opcional
	 */
	@GetMapping("/items")
	PageResponse<ItemCardView> searchItems(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String type, @RequestParam(required = false) String q,
			@RequestParam(required = false) String category, @RequestParam(required = false) String tag,
			@Parameter(description = "clave:v1|v2 o clave:min..max") @RequestParam(required = false) List<String> attr,
			@Parameter(description = "Salió desde este día") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate releasedFrom,
			@Parameter(description = "Salió hasta este día") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate releasedTo,
			@RequestParam(required = false) String sort, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "24") int size) {
		return service.searchPublic(
				new ItemService.PublicQuery(hobby, type, q, category, tag, attr, sort, page, size, new ItemSearch.Released(releasedFrom, releasedTo)));
	}

	/** Items publicados por tipo de contenido de un hobby (para ocultar los tipos vacíos). */
	@GetMapping("/items/type-counts")
	java.util.Map<String, Long> countItemsByType(@RequestParam String hobby) {
		return service.countByType(hobby);
	}

	/** Facetas del catálogo de un tipo con los mismos filtros que la búsqueda (requiere {@code type}). */
	@GetMapping("/items/facets")
	List<FacetView> searchItemFacets(@RequestParam(required = false) String hobby, @RequestParam String type,
			@RequestParam(required = false) String q, @RequestParam(required = false) String category,
			@RequestParam(required = false) String tag,
			@Parameter(description = "clave:v1|v2 o clave:min..max") @RequestParam(required = false) List<String> attr,
			@Parameter(description = "Salió desde este día") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate releasedFrom,
			@Parameter(description = "Salió hasta este día") @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate releasedTo,
			@Parameter(description = "Solo estos atributos; sin él, todos") @RequestParam(required = false) List<String> keys) {
		return service.facets(new ItemService.PublicQuery(hobby, type, q, category, tag, attr, null, 0, 1,
				new ItemSearch.Released(releasedFrom, releasedTo)), keys);
	}

	@GetMapping("/items/autocomplete")
	List<ItemSuggestionView> autocompleteItems(@RequestParam String q, @RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section,
			@RequestParam(defaultValue = "8") int limit) {
		return service.autocomplete(q, hobby, section, limit);
	}

	@GetMapping("/items/{id}")
	ItemDetailView getItem(@PathVariable UUID id) {
		return service.detail(id);
	}

	@GetMapping("/items/{id}/relations")
	List<ItemRelationView> listItemRelations(@PathVariable UUID id,
			@RequestParam(required = false) ItemRelation.Type type) {
		return service.relationsOf(id, type);
	}

	@PostMapping("/items")
	@ResponseStatus(HttpStatus.CREATED)
	@RequiresFeature(ItemService.PROPOSE)
	ItemDetailView proposeItem(@Valid @RequestBody CreateItemRequest request) {
		return service.propose(request);
	}

	/** {@code If-Match} opcional con la {@code version} leída: 409 si cambió. */
	@PatchMapping("/items/{id}")
	ItemDetailView updateItem(@PathVariable UUID id, @RequestBody UpdateItemRequest request,
			@RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
		return service.update(id, request, version(ifMatch));
	}

	@DeleteMapping("/items/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteItem(@PathVariable UUID id) {
		service.delete(id);
	}

	/** Items propuestos por el usuario, en cualquier estado. */
	@GetMapping("/me/proposals")
	PageResponse<ItemCardView> listMyProposals(@RequestParam(required = false) String hobby,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "24") int size) {
		return service.myProposals(CurrentUser.id(), hobby, page, size);
	}

	/** Cuántas propuestas mías hay en cada hobby (ADR-192). */
	@GetMapping("/me/proposals/hobbies")
	List<com.hobbycenter.shared.web.HobbyCount> countMyProposalsByHobby() {
		return service.myProposalsByHobby(CurrentUser.id());
	}

	/** En qué hobbies hay items con ese texto, el del que más se parece primero (ADR-192). */
	@GetMapping("/items/search-hobbies")
	List<com.hobbycenter.shared.web.HobbyCount> countItemsByHobby(@RequestParam String q) {
		return service.hobbiesMatching(q);
	}

	static Integer version(String ifMatch) {
		if (ifMatch == null || ifMatch.isBlank()) {
			return null;
		}
		String value = ifMatch.trim().replaceFirst("^W/", "").replace("\"", "");
		try {
			return Integer.valueOf(value);
		}
		catch (NumberFormatException ex) {
			throw ApiException.badRequest("invalid-if-match", "If-Match must be the item version");
		}
	}

}
