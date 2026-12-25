package com.hobbycenter.integration.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Carga inicial del catálogo desde «Puesta en marcha» (ADR-110). */
@RestController
@RequestMapping("/api/v1")
class CatalogSetupController {

	private final CatalogSetupService setup;

	CatalogSetupController(CatalogSetupService setup) {
		this.setup = setup;
	}

	/**
	 * @param state READY, NEEDS_CREDENTIALS, IMPORTING o UNAVAILABLE
	 * @param lastJob la última importación (con sus cifras), si la hubo
	 */
	record CatalogSourceView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String name,
			@Schema(requiredMode = REQUIRED) String hobby, String hobbyName, @Schema(requiredMode = REQUIRED) boolean active,
			@Schema(requiredMode = REQUIRED) boolean needsCredentials, @Schema(requiredMode = REQUIRED) String state,
			@Schema(requiredMode = REQUIRED) long imported, IntegrationsController.JobView lastJob) {
	}

	/**
	 * @param perSource items más populares a importar de cada fuente (por defecto 200, hasta 5000)
	 * @param onlyActive deja como están las fuentes apagadas; si no, las enciende
	 */
	record CatalogLoadRequest(Integer perSource, Boolean onlyActive) {
	}

	/** @param outcome STARTED, ALREADY_RUNNING, NEEDS_CREDENTIALS o FAILED */
	record CatalogLoadResult(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String outcome,
			String error) {
	}

	@GetMapping("/admin/setup/catalog")
	@PreAuthorize("hasAuthority('integration.manage')")
	List<CatalogSourceView> listCatalogSources() {
		return setup.sources()
			.stream()
			.map(s -> new CatalogSourceView(s.code(), s.name(), s.hobby(), s.hobbyName(), s.active(), s.needsCredentials(),
					s.state(), s.imported(), s.lastJob() == null ? null : IntegrationsController.JobView.of(s.lastJob())))
			.toList();
	}

	/** Lanza la carga inicial en todas las fuentes que se pueden usar (en segundo plano). */
	@PostMapping("/admin/setup/catalog/load")
	@ResponseStatus(HttpStatus.ACCEPTED)
	@PreAuthorize("hasAuthority('integration.manage')")
	List<CatalogLoadResult> loadInitialCatalog(@RequestBody(required = false) CatalogLoadRequest r) {
		int perSource = r == null || r.perSource() == null ? CatalogSetupService.DEFAULT_PER_SOURCE : r.perSource();
		return setup.load(perSource, r != null && Boolean.TRUE.equals(r.onlyActive()), CurrentUser.id())
			.stream()
			.map(x -> new CatalogLoadResult(x.code(), x.outcome(), x.error()))
			.toList();
	}

}
