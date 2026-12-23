package com.hobbycenter.dashboard.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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

import com.hobbycenter.dashboard.internal.DashboardDtos.CreateDashboardRequest;
import com.hobbycenter.dashboard.internal.DashboardDtos.DashboardRequest;
import com.hobbycenter.dashboard.internal.DashboardDtos.DashboardSummaryView;
import com.hobbycenter.dashboard.internal.DashboardDtos.DashboardView;
import com.hobbycenter.dashboard.internal.DashboardDtos.ShareTemplateRequest;
import com.hobbycenter.dashboard.internal.DashboardDtos.SharedDashboardView;
import com.hobbycenter.dashboard.internal.DashboardDtos.StatusCountView;
import com.hobbycenter.dashboard.internal.DashboardDtos.TemplateView;
import com.hobbycenter.dashboard.internal.DashboardDtos.TemplateVisibilityRequest;
import com.hobbycenter.dashboard.internal.DashboardDtos.ThemeOptionView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetDataView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetOptionView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetPreviewRequest;
import com.hobbycenter.shared.security.CurrentUser;

import jakarta.validation.Valid;

/** Dashboards, widgets disponibles, temas y plantillas (Documentacion/05-api-rest.md#dashboard). */
@RestController
@RequestMapping("/api/v1")
class DashboardsController {

	private final DashboardService service;

	private final TemplateService templates;

	DashboardsController(DashboardService service, TemplateService templates) {
		this.service = service;
		this.templates = templates;
	}

	@GetMapping("/me/dashboards")
	List<DashboardSummaryView> listMyDashboards() {
		return service.myDashboards(CurrentUser.id());
	}

	@PostMapping("/me/dashboards")
	@ResponseStatus(HttpStatus.CREATED)
	DashboardView createDashboard(@Valid @RequestBody CreateDashboardRequest request) {
		return service.create(CurrentUser.id(), request);
	}

	/** Dashboard de inicio; lo crea desde la plantilla HOME si el usuario no tiene ninguno. */
	@GetMapping("/me/dashboards/default")
	DashboardView getDefaultDashboard() {
		return service.defaultDashboard(CurrentUser.id());
	}

	@GetMapping("/me/dashboards/{id}")
	DashboardView getMyDashboard(@PathVariable UUID id) {
		return service.myDashboard(CurrentUser.id(), id);
	}

	@PutMapping("/me/dashboards/{id}")
	DashboardView saveDashboard(@PathVariable UUID id, @Valid @RequestBody DashboardRequest request) {
		return service.save(CurrentUser.id(), id, request);
	}

	@DeleteMapping("/me/dashboards/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteDashboard(@PathVariable UUID id) {
		service.delete(CurrentUser.id(), id);
	}

	@PostMapping("/me/dashboards/{id}/share-as-template")
	@ResponseStatus(HttpStatus.CREATED)
	TemplateView shareDashboardAsTemplate(@PathVariable UUID id, @Valid @RequestBody ShareTemplateRequest request) {
		return templates.share(CurrentUser.id(), id, request);
	}

	/** Datos de un widget aún sin guardar (editor). */
	@PostMapping("/me/widgets/preview")
	WidgetDataView previewWidget(@Valid @RequestBody WidgetPreviewRequest request) {
		return service.preview(CurrentUser.id(), request);
	}

	/** Catálogo de widgets activos, con lo que no se puede usar marcado en {@code unavailable}. */
	@GetMapping("/widgets")
	List<WidgetOptionView> listWidgets(@RequestParam(required = false) String hobby) {
		return service.widgetOptions(CurrentUser.id(), hobby);
	}

	/** Estados de seguimiento, por su nombre, para configurar NOW_PLAYING (sin hobby: los de todos, ADR-172). */
	@GetMapping("/widgets/tracking-states")
	List<StatusCountView> listWidgetTrackingStates(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String part) {
		return service.trackingStates(hobby, part);
	}

	@GetMapping("/themes")
	List<ThemeOptionView> listThemes() {
		return service.themeOptions(CurrentUser.id());
	}

	@GetMapping("/dashboard-templates")
	List<TemplateView> listDashboardTemplates(@RequestParam(required = false) String hobby) {
		return templates.list(CurrentUser.id(), hobby);
	}

	// --- Público --------------------------------------------------------------------

	/** Dashboard propio o público (perfil público y dashboard PUBLIC, ADR-038). */
	@GetMapping("/shared-dashboards")
	List<SharedDashboardView> listSharedDashboards(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String owner,
			@RequestParam(defaultValue = "RATING") DashboardRatings.Sort sort) {
		return service.sharedDashboards(CurrentUser.id(), hobby, owner, sort);
	}

	/** Quién tiene paneles públicos, para filtrar por persona (ADR-262). */
	@GetMapping("/shared-dashboards/owners")
	List<DashboardDtos.SharedDashboardOwnerView> listSharedDashboardOwners(@RequestParam(required = false) String hobby) {
		return service.sharedDashboardOwners(CurrentUser.id(), hobby);
	}

	@PutMapping("/dashboards/{id}/rating")
	DashboardDtos.DashboardRatingView rateDashboard(@PathVariable UUID id,
			@Valid @RequestBody DashboardDtos.DashboardRatingRequest request) {
		return service.rate(CurrentUser.id(), id, request.stars());
	}

	@DeleteMapping("/dashboards/{id}/rating")
	DashboardDtos.DashboardRatingView clearDashboardRating(@PathVariable UUID id) {
		return service.rate(CurrentUser.id(), id, null);
	}

	@GetMapping("/dashboards/{id}")
	DashboardView getDashboard(@PathVariable UUID id) {
		return service.publicDashboard(id, CurrentUser.idIfPresent());
	}

	/**
	 * @param hobby desde dónde se mira (con {@code part}, su juego o categoría): lo general se queda en ello (ADR-256)
	 * @param mine el panel de otra persona, con los datos de quien mira (ADR-264)
	 */
	@GetMapping("/dashboards/{id}/widgets/{widgetId}/data")
	WidgetDataView getWidgetData(@PathVariable UUID id, @PathVariable UUID widgetId,
			@RequestParam(required = false) String hobby, @RequestParam(required = false) String part,
			@RequestParam(defaultValue = "false") boolean mine) {
		return service.widgetData(id, widgetId, hobby, part, mine, CurrentUser.idIfPresent());
	}

	@GetMapping("/users/{username}/dashboards")
	List<DashboardSummaryView> listUserDashboards(@PathVariable String username) {
		return service.userDashboards(username, CurrentUser.idIfPresent());
	}

	// --- Admin ----------------------------------------------------------------------

	@GetMapping("/admin/dashboard-templates")
	@PreAuthorize("hasAuthority('config.read')")
	List<TemplateView> listAdminDashboardTemplates() {
		return templates.all();
	}

	@PatchMapping("/admin/dashboard-templates/{id}")
	@PreAuthorize("hasAuthority('config.write')")
	TemplateView updateDashboardTemplate(@PathVariable UUID id, @RequestBody TemplateVisibilityRequest request) {
		return templates.setPublic(id, request.isPublic());
	}

	@DeleteMapping("/admin/dashboard-templates/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('config.write')")
	void deleteDashboardTemplate(@PathVariable UUID id) {
		templates.delete(id);
	}

}
