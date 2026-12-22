package com.hobbycenter.content.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.content.internal.CatalogQualityService.Missing;
import com.hobbycenter.content.internal.CatalogQualityService.Priority;
import com.hobbycenter.content.internal.ItemDtos.ItemCardView;
import com.hobbycenter.content.internal.ItemDtos.PendingCountView;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** Calidad del catálogo (ADR-082): items incompletos y posibles duplicados en bloque. */
@RestController
@RequestMapping("/api/v1/admin/items")
@PreAuthorize("hasAuthority('content.item.moderate') or hasAuthority('content.item.write')")
class CatalogQualityController {

	private final CatalogQualityService service;

	CatalogQualityController(CatalogQualityService service) {
		this.service = service;
	}

	record IncompleteItemView(@Schema(requiredMode = REQUIRED) ItemCardView item,
			@Schema(requiredMode = REQUIRED) Priority priority,
			@Schema(requiredMode = REQUIRED) boolean missingCover,
			@Schema(requiredMode = REQUIRED) boolean missingDescription,
			@Schema(requiredMode = REQUIRED) boolean missingReleaseDate,
			@Schema(requiredMode = REQUIRED) List<String> missingAttributes) {
	}

	record IncompleteCountsView(@Schema(requiredMode = REQUIRED) long high,
			@Schema(requiredMode = REQUIRED) long medium, @Schema(requiredMode = REQUIRED) long low,
			@Schema(requiredMode = REQUIRED) long cover, @Schema(requiredMode = REQUIRED) long attributes,
			@Schema(requiredMode = REQUIRED) long releaseDate, @Schema(requiredMode = REQUIRED) long description) {
	}

	/** @param same en qué coinciden los dos, ya traducido; {@code different}, en qué no (ADR-235) */
	record DuplicatePairView(@Schema(requiredMode = REQUIRED) ItemCardView item,
			@Schema(requiredMode = REQUIRED) ItemCardView other, @Schema(requiredMode = REQUIRED) double similarity,
			@Schema(requiredMode = REQUIRED) List<String> same, @Schema(requiredMode = REQUIRED) List<String> different) {
	}

	/**
	 * @param total parejas encontradas hasta ahora
	 * @param pending items que faltan por comparar (se hace en segundo plano)
	 */
	record DuplicatesView(@Schema(requiredMode = REQUIRED) List<DuplicatePairView> pairs,
			@Schema(requiredMode = REQUIRED) long total, @Schema(requiredMode = REQUIRED) long pending) {
	}

	record DismissDuplicateRequest(@NotNull UUID itemId, @NotNull UUID otherId) {
	}

	/** Cuántos hay por completar de cada hobby y sección, para elegir uno con algo pendiente. */
	@GetMapping("/incomplete/by-hobby")
	List<PendingCountView> countIncompleteByHobby() {
		return service.incompleteByHobby();
	}

	/** Cuántas parejas de posibles duplicados hay de cada hobby y sección. */
	@GetMapping("/duplicates/by-hobby")
	List<PendingCountView> countDuplicatesByHobby() {
		return service.duplicatesByHobby();
	}

	/** Cuántos hay por completar, por prioridad y por lo que falta. */
	@GetMapping("/incomplete/counts")
	IncompleteCountsView countIncompleteItems(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section, @RequestParam(required = false) String type) {
		CatalogQualityService.IncompleteCounts c = service.incompleteCounts(hobby, section, type);
		return new IncompleteCountsView(c.high(), c.medium(), c.low(), c.cover(), c.attributes(), c.releaseDate(),
				c.description());
	}

	/**
	 * Items publicados a los que les falta algo, lo más urgente primero (ADR-150). Sin {@code missing}
	 * ni {@code priority}, los de prioridad alta y media.
	 */
	@GetMapping("/incomplete")
	PageResponse<IncompleteItemView> listIncompleteItems(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section, @RequestParam(required = false) String type, @RequestParam(required = false) Missing missing,
			@RequestParam(required = false) Priority priority,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "24") int size) {
		PageResponse<CatalogQualityService.Incomplete> p = service.incomplete(hobby, section, type, missing, priority,
				page, size);
		return new PageResponse<>(
				p.content()
					.stream()
					.map(i -> new IncompleteItemView(i.item(), i.priority(), i.missingCover(), i.missingDescription(),
							i.missingReleaseDate(), i.missingAttributes()))
					.toList(),
				p.page(), p.size(), p.totalElements(), p.totalPages());
	}

	/** Parejas del mismo tipo de un hobby con títulos muy parecidos, las más parecidas primero (ADR-192). */
	@GetMapping("/duplicates")
	DuplicatesView listDuplicateItems(@RequestParam String hobby, @RequestParam(required = false) String section,
			@RequestParam(required = false) String type,
			@RequestParam(defaultValue = "30") int limit, @RequestParam(defaultValue = "0") int offset) {
		CatalogQualityService.Duplicates d = service.duplicates(hobby, section, type, limit, offset);
		return new DuplicatesView(
				d.pairs().stream().map(p -> new DuplicatePairView(p.item(), p.other(), p.similarity(), p.same(), p.different())).toList(),
				d.total(), d.pending());
	}

	/** «No son el mismo»: la pareja deja de proponerse. */
	@PostMapping("/duplicates/dismissals")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('content.item.moderate')")
	void dismissDuplicateItems(@Valid @RequestBody DismissDuplicateRequest request) {
		service.dismiss(request.itemId(), request.otherId());
	}

}
