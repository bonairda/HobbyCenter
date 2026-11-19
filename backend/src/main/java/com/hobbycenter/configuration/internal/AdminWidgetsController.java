package com.hobbycenter.configuration.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.configuration.WidgetCatalog.Theme;
import com.hobbycenter.configuration.WidgetCatalog.WidgetDefinition;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** Administración del catálogo de widgets y de los temas de dashboard. */
@RestController
@RequestMapping("/api/v1/admin")
class AdminWidgetsController {

	private final WidgetCatalogService service;

	AdminWidgetsController(WidgetCatalogService service) {
		this.service = service;
	}

	record AdminWidgetView(@Schema(requiredMode = REQUIRED) String code,
			@Schema(requiredMode = REQUIRED) Map<String, String> name, String moduleCode, String requiredFeature,
			@Schema(requiredMode = REQUIRED) Map<String, Object> configSchema, @Schema(requiredMode = REQUIRED) int defaultW,
			@Schema(requiredMode = REQUIRED) int defaultH, @Schema(requiredMode = REQUIRED) int minW,
			@Schema(requiredMode = REQUIRED) int minH, @Schema(requiredMode = REQUIRED) boolean active) {

		static AdminWidgetView of(WidgetDefinition w) {
			return new AdminWidgetView(w.code(), w.name(), w.moduleCode(), w.requiredFeature(), w.configSchema(),
					w.defaultW(), w.defaultH(), w.minW(), w.minH(), w.active());
		}

	}

	record WidgetRequest(@NotNull Map<String, String> name, String requiredFeature, int defaultW, int defaultH,
			int minW, int minH, boolean active) {
	}

	record AdminThemeView(@Schema(requiredMode = REQUIRED) String code,
			@Schema(requiredMode = REQUIRED) Map<String, String> name,
			@Schema(requiredMode = REQUIRED) Map<String, Object> tokens, String requiredFeature,
			@Schema(requiredMode = REQUIRED) boolean active) {

		static AdminThemeView of(Theme t) {
			return new AdminThemeView(t.code(), t.name(), t.tokens(), t.requiredFeature(), t.active());
		}

	}

	/** @param tokens colores #rrggbb, p.ej. {@code {"accent": "#0277bd"}} */
	record ThemeRequest(String code, @NotNull Map<String, String> name, Map<String, Object> tokens,
			String requiredFeature, boolean active) {

		WidgetCatalogService.ThemeData data() {
			return new WidgetCatalogService.ThemeData(name, tokens, requiredFeature, active);
		}

	}

	@GetMapping("/widget-definitions")
	@PreAuthorize("hasAuthority('config.read')")
	List<AdminWidgetView> listWidgetDefinitions() {
		return service.widgets().stream().map(AdminWidgetView::of).toList();
	}

	@PutMapping("/widget-definitions/{code}")
	@PreAuthorize("hasAuthority('config.write')")
	AdminWidgetView updateWidgetDefinition(@PathVariable String code, @Valid @RequestBody WidgetRequest r) {
		return AdminWidgetView.of(service.updateWidget(code, new WidgetCatalogService.WidgetData(r.name(),
				r.requiredFeature(), r.defaultW(), r.defaultH(), r.minW(), r.minH(), r.active())));
	}

	@GetMapping("/themes")
	@PreAuthorize("hasAuthority('config.read')")
	List<AdminThemeView> listAdminThemes() {
		return service.themes().stream().map(AdminThemeView::of).toList();
	}

	@PostMapping("/themes")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('config.write')")
	AdminThemeView createTheme(@Valid @RequestBody ThemeRequest request) {
		return AdminThemeView.of(service.createTheme(request.code(), request.data()));
	}

	@PutMapping("/themes/{code}")
	@PreAuthorize("hasAuthority('config.write')")
	AdminThemeView updateTheme(@PathVariable String code, @Valid @RequestBody ThemeRequest request) {
		return AdminThemeView.of(service.updateTheme(code, request.data()));
	}

}
