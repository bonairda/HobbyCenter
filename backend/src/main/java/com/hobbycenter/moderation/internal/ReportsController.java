package com.hobbycenter.moderation.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.moderation.internal.ReportService.ReportRequest;
import com.hobbycenter.moderation.internal.ReportService.ReportView;
import com.hobbycenter.moderation.internal.ReportService.ResolveReportRequest;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;

/** Reportar contenido y gestionar los reportes. */
@RestController
@RequestMapping("/api/v1")
class ReportsController {

	private final ReportService service;

	ReportsController(ReportService service) {
		this.service = service;
	}

	record ReportCreatedView(@Schema(requiredMode = REQUIRED) UUID id) {
	}

	@PostMapping("/reports")
	@ResponseStatus(HttpStatus.CREATED)
	ReportCreatedView createReport(@Valid @RequestBody ReportRequest request) {
		return new ReportCreatedView(service.report(CurrentUser.id(), request));
	}

	/** Por defecto, los abiertos (OPEN, IN_REVIEW), los más antiguos primero. {@code hobby}: slug o «general». */
	@GetMapping("/admin/reports")
	@PreAuthorize("hasAuthority('moderation.report.manage')")
	PageResponse<ReportView> listReports(@RequestParam(required = false) List<ReportService.Status> status,
			@RequestParam(required = false) String hobby, @RequestParam(required = false) Boolean automatic,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "24") int size) {
		return service.list(statuses(status), hobby, automatic, page, size);
	}

	record ItemProposerView(@Schema(requiredMode = REQUIRED) UUID itemId, @Schema(requiredMode = REQUIRED) String username) {
	}

	/** Quién ha propuesto estos items (hasta 100). */
	@GetMapping("/admin/item-proposers")
	@PreAuthorize("hasAuthority('content.item.moderate')")
	List<ItemProposerView> listItemProposers(@RequestParam List<UUID> ids) {
		return service.proposers(ids.stream().distinct().limit(100).toList())
			.entrySet()
			.stream()
			.map(e -> new ItemProposerView(e.getKey(), e.getValue()))
			.toList();
	}

	/** Cuántos hay en cada hobby, con los mismos filtros. */
	@GetMapping("/admin/reports/counts")
	@PreAuthorize("hasAuthority('moderation.report.manage')")
	List<com.hobbycenter.shared.web.HobbyCount> countReports(
			@RequestParam(required = false) List<ReportService.Status> status,
			@RequestParam(required = false) Boolean automatic) {
		return service.counts(statuses(status), automatic);
	}

	private static Set<ReportService.Status> statuses(List<ReportService.Status> status) {
		return status == null || status.isEmpty() ? Set.of() : EnumSet.copyOf(status);
	}

	@PostMapping("/admin/reports/{id}/resolve")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('moderation.report.manage')")
	void resolveReport(@PathVariable UUID id, @RequestBody(required = false) ResolveReportRequest request) {
		service.close(id, CurrentUser.id(), true, request);
	}

	enum BulkReportAction {
		RESOLVE, DISMISS
	}

	record BulkReportsRequest(@jakarta.validation.constraints.NotNull List<UUID> ids,
			@jakarta.validation.constraints.NotNull BulkReportAction action, String resolution, Boolean removeContent) {
	}

	/** Resolver (y quizá retirar el contenido) o descartar varios reportes a la vez (ADR-088). */
	@PostMapping("/admin/reports/bulk")
	@PreAuthorize("hasAuthority('moderation.report.manage')")
	List<com.hobbycenter.shared.web.Bulk.BulkOutcome> bulkCloseReports(
			@jakarta.validation.Valid @RequestBody BulkReportsRequest r) {
		boolean resolve = r.action() == BulkReportAction.RESOLVE;
		ResolveReportRequest request = new ResolveReportRequest(r.resolution(),
				resolve && Boolean.TRUE.equals(r.removeContent()), false, false);
		UUID moderator = CurrentUser.id();
		return com.hobbycenter.shared.web.Bulk.run(r.ids(), id -> {
			try {
				service.close(id, moderator, resolve, request);
			}
			catch (com.hobbycenter.shared.web.ApiException e) {
				// Otro reporte elegido ya retiró lo mismo y cerró también este
				if (!Boolean.TRUE.equals(request.removeContent()) || !"report-closed".equals(e.type())) {
					throw e;
				}
			}
		});
	}

	@PostMapping("/admin/reports/{id}/dismiss")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('moderation.report.manage')")
	void dismissReport(@PathVariable UUID id, @RequestBody(required = false) ResolveReportRequest request) {
		service.close(id, CurrentUser.id(), false, request);
	}

}
