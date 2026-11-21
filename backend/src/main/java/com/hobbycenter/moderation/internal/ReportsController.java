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

	/** Por defecto, los abiertos (OPEN, IN_REVIEW), los más antiguos primero. */
	@GetMapping("/admin/reports")
	@PreAuthorize("hasAuthority('moderation.report.manage')")
	PageResponse<ReportView> listReports(@RequestParam(required = false) List<ReportService.Status> status,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "24") int size) {
		Set<ReportService.Status> statuses = status == null || status.isEmpty() ? Set.of() : EnumSet.copyOf(status);
		return service.list(statuses, page, size);
	}

	@PostMapping("/admin/reports/{id}/resolve")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('moderation.report.manage')")
	void resolveReport(@PathVariable UUID id, @RequestBody(required = false) ResolveReportRequest request) {
		service.close(id, CurrentUser.id(), true, request == null ? null : request.resolution(),
				request != null && Boolean.TRUE.equals(request.removeContent()));
	}

	@PostMapping("/admin/reports/{id}/dismiss")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('moderation.report.manage')")
	void dismissReport(@PathVariable UUID id, @RequestBody(required = false) ResolveReportRequest request) {
		service.close(id, CurrentUser.id(), false, request == null ? null : request.resolution(),
				request != null && Boolean.TRUE.equals(request.removeContent()));
	}

}
