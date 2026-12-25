package com.hobbycenter.integration.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * Integraciones: administración ({@code /admin/integrations}) y uso por los usuarios
 * (buscar en el catálogo externo e importar un item).
 */
@RestController
@RequestMapping("/api/v1")
class IntegrationsController {

	private final IntegrationService service;

	IntegrationsController(IntegrationService service) {
		this.service = service;
	}

	// --- Vistas ------------------------------------------------------------------------

	/**
	 * @param hasCredentials tiene las credenciales que pide (siempre, si no pide ninguna)
	 * @param credentialKeys claves que pide el conector; los valores nunca se devuelven
	 * @param mapping traducción de ids del proveedor a valores del schema
	 */
	record IntegrationView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String name,
			String hobby, String targetType, @Schema(requiredMode = REQUIRED) boolean active,
			@Schema(requiredMode = REQUIRED) boolean hasCredentials,
			@Schema(requiredMode = REQUIRED) List<String> credentialKeys, String scheduleCron,
			@Schema(requiredMode = REQUIRED) Map<String, Object> mapping, Instant lastSyncAt,
			@Schema(requiredMode = REQUIRED) long references, @Schema(requiredMode = REQUIRED) int version,
			@Schema(requiredMode = REQUIRED, description = "Configurada desde administración (API REST genérica)") boolean custom) {

		static IntegrationView of(IntegrationService.IntegrationInfo info) {
			Integration i = info.integration();
			return new IntegrationView(i.getCode(), i.getName(), info.hobbySlug(), info.targetType(), i.isActive(),
					i.hasCredentials() || info.credentialKeys().isEmpty(), info.credentialKeys(), i.getScheduleCron(), i.getMapping(), i.getLastSyncAt(),
					info.references(), i.getVersion(), GenericRestConnector.CODE.equals(i.getConnector()));
		}

	}

	record IntegrationRequest(boolean active, String scheduleCron, Map<String, Object> mapping,
			Map<String, String> credentials) {
	}

	record JobView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String type,
			@Schema(requiredMode = REQUIRED) String status, @Schema(requiredMode = REQUIRED) Map<String, Object> params,
			@Schema(requiredMode = REQUIRED) Map<String, Object> stats, String error,
			@Schema(requiredMode = REQUIRED) Instant createdAt, Instant startedAt, Instant finishedAt,
			UUID requestedBy) {

		static JobView of(IntegrationJob j) {
			return new JobView(j.getId(), j.getType().name(), j.getStatus().name(), j.getParams(), j.getStats(),
					j.getError(), j.getCreatedAt(), j.getStartedAt(), j.getFinishedAt(), j.getRequestedBy());
		}

	}

	/**
	 * @param type FULL (los más populares, hasta {@code limit}) o INCREMENTAL
	 * @param all con FULL, todo lo que tenga la fuente y falte en el catálogo (ADR-128); con INCREMENTAL,
	 * todo lo ya importado otra vez, haya cambiado o no (ADR-279)
	 */
	record JobRequest(@NotNull IntegrationJob.Type type, Integer limit, Boolean all) {
	}

	record ProviderView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String name,
			String section) {
	}

	/** @param itemId item del catálogo si ya está importado */
	/**
	 * @param itemId item ya importado de este proveedor
	 * @param similarItemId item del catálogo con un título muy parecido (posible duplicado)
	 */
	record ExternalHitView(@Schema(requiredMode = REQUIRED) String externalId,
			@Schema(requiredMode = REQUIRED) String title, Integer year, String coverUrl,
			@Schema(requiredMode = REQUIRED) List<String> platforms, UUID itemId, UUID similarItemId,
			String similarItemTitle) {
	}

	record ImportBatchRequest(@jakarta.validation.constraints.NotEmpty
	@jakarta.validation.constraints.Size(max = IntegrationService.MAX_BATCH) List<String> externalIds) {
	}

	record ImportBatchResultView(@Schema(requiredMode = REQUIRED) String externalId, UUID itemId,
			@Schema(requiredMode = REQUIRED) String status, String error) {
	}

	record ImportedItemView(@Schema(requiredMode = REQUIRED) UUID itemId, String hobby,
			@Schema(requiredMode = REQUIRED) boolean created) {
	}

	// --- Administración ------------------------------------------------------------------

	@GetMapping("/admin/integrations")
	@PreAuthorize("hasAuthority('integration.manage')")
	List<IntegrationView> listIntegrations() {
		return service.list().stream().map(IntegrationView::of).toList();
	}

	@PutMapping("/admin/integrations/{code}")
	@PreAuthorize("hasAuthority('integration.manage')")
	IntegrationView updateIntegration(@PathVariable String code, @RequestBody IntegrationRequest r,
			@RequestHeader(name = "If-Match", required = false) Integer ifMatch) {
		return IntegrationView.of(service.configure(code,
				new IntegrationService.ConfigData(r.active(), r.scheduleCron(), r.mapping(), r.credentials()), ifMatch));
	}

	/**
	 * @param rest configuración de la API (ver ADR-065): baseUrl, rutas de búsqueda y detalle y
	 * dónde está cada dato en el JSON
	 */
	record CreateIntegrationRequest(@jakarta.validation.constraints.NotBlank String name,
			@jakarta.validation.constraints.NotBlank String hobby, @jakarta.validation.constraints.NotBlank String contentType,
			@io.swagger.v3.oas.annotations.media.Schema(requiredMode = REQUIRED) Map<String, Object> rest, String apiKey) {
	}

	/** Fuente nueva desde una API REST con JSON, sin tocar código (se crea inactiva). */
	@PostMapping("/admin/integrations")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('integration.manage')")
	IntegrationView createIntegration(@jakarta.validation.Valid @RequestBody CreateIntegrationRequest r) {
		return IntegrationView.of(service.create(r.name(), r.hobby(), r.contentType(),
				new java.util.HashMap<>(Map.of("rest", r.rest() == null ? Map.of() : r.rest())),
				r.apiKey() == null ? null : Map.of("apiKey", r.apiKey())));
	}

	/** Borra una fuente configurada desde administración (las del código no se pueden borrar). */
	@org.springframework.web.bind.annotation.DeleteMapping("/admin/integrations/{code}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('integration.manage')")
	void deleteIntegration(@PathVariable String code) {
		service.delete(code);
	}

	@PostMapping("/admin/integrations/{code}/test")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('integration.manage')")
	void testIntegration(@PathVariable String code) {
		service.test(code);
	}

	@GetMapping("/admin/integrations/{code}/jobs")
	@PreAuthorize("hasAuthority('integration.manage')")
	List<JobView> listIntegrationJobs(@PathVariable String code, @RequestParam(defaultValue = "20") int limit) {
		return service.jobs(code, limit).stream().map(JobView::of).toList();
	}

	@PostMapping("/admin/integrations/{code}/jobs")
	@ResponseStatus(HttpStatus.ACCEPTED)
	@PreAuthorize("hasAuthority('integration.manage')")
	JobView startIntegrationJob(@PathVariable String code, @RequestBody @jakarta.validation.Valid JobRequest r) {
		return JobView.of(service.startJob(code, r.type(), r.limit(), Boolean.TRUE.equals(r.all()), CurrentUser.id()));
	}

	/** Trae lo nuevo de todas las fuentes en uso, en segundo plano (ADR-318). */
	@PostMapping("/admin/integrations/sync")
	@ResponseStatus(HttpStatus.ACCEPTED)
	@PreAuthorize("hasAuthority('integration.manage')")
	QuickRunView syncAllIntegrations() {
		return QuickRunView.of(service.syncAll(CurrentUser.id()));
	}

	/** Vuelve a poner en marcha las importaciones que se quedaron a medias (ADR-318). */
	@PostMapping("/admin/integrations/resume")
	@ResponseStatus(HttpStatus.ACCEPTED)
	@PreAuthorize("hasAuthority('integration.manage')")
	QuickRunView resumeStuckIntegrations() {
		return QuickRunView.of(service.resumeStuck(CurrentUser.id()));
	}

	/**
	 * @param running ya estaban importando
	 * @param failed no se han podido lanzar
	 */
	record QuickRunView(@Schema(requiredMode = REQUIRED) int started, @Schema(requiredMode = REQUIRED) int running,
			@Schema(requiredMode = REQUIRED) int failed) {

		static QuickRunView of(IntegrationService.QuickRun r) {
			return new QuickRunView(r.started(), r.running(), r.failed());
		}
	}

	/** Detiene una importación en cola o en curso; lo ya importado se queda. */
	@PostMapping("/admin/integrations/{code}/jobs/{jobId}/cancel")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('integration.manage')")
	void cancelIntegrationJob(@PathVariable String code, @PathVariable UUID jobId) {
		service.cancelJob(code, jobId);
	}

	// --- Usuarios ---------------------------------------------------------------------------

	/** Proveedores externos disponibles en un hobby. */
	@GetMapping("/integrations")
	List<ProviderView> listIntegrationProviders(@RequestParam String hobby) {
		return service.providers(hobby).stream().map(i -> new ProviderView(i.getCode(), i.getName(), service.section(i))).toList();
	}

	@GetMapping("/integrations/{code}/search")
	List<ExternalHitView> searchExternalCatalog(@PathVariable String code, @RequestParam String q,
			@RequestParam(defaultValue = "10") int limit, @RequestParam(required = false) String set,
			@RequestParam(required = false) String number, @RequestParam(required = false) Integer total,
			@RequestParam(required = false) String passcode) {
		return service.search(code, q, new CatalogConnector.PrintRef(q, set, number, total, passcode), limit)
			.stream()
			.map(h -> new ExternalHitView(h.hit().externalId(), h.hit().title(), h.hit().year(), h.hit().coverUrl(),
					h.hit().platforms(), h.itemId(), h.similar() == null ? null : h.similar().id(),
					h.similar() == null ? null
							: java.util.Optional.ofNullable(com.hobbycenter.shared.i18n.I18n.resolve(h.similar().titleI18n()))
								.orElse(h.similar().title())))
			.toList();
	}

	/** Importación guiada: varios items del proveedor de una vez (máx. 50). */
	@PostMapping("/admin/integrations/{code}/imports")
	@PreAuthorize("hasAuthority('integration.manage')")
	List<ImportBatchResultView> importExternalItems(@PathVariable String code,
			@RequestBody @jakarta.validation.Valid ImportBatchRequest r) {
		return service.importBatch(code, r.externalIds())
			.stream()
			.map(b -> new ImportBatchResultView(b.externalId(), b.itemId(), b.status(), b.error()))
			.toList();
	}

	/** @param updated la ficha ha cambiado: hay que volver a leerla */
	record PriceRefreshView(@Schema(requiredMode = REQUIRED) boolean updated) {
	}

	/** Pone al día el precio de una carta si lleva más de un día sin mirarse (ADR-174). */
	@PostMapping("/items/{id}/price-refresh")
	PriceRefreshView refreshItemPrices(@PathVariable UUID id) {
		return new PriceRefreshView(service.refreshPrices(id));
	}

	@PostMapping("/items/import/{code}/{externalId}")
	ResponseEntity<ImportedItemView> importExternalItem(@PathVariable String code, @PathVariable String externalId) {
		IntegrationService.Imported imported = service.importOne(code, externalId);
		return ResponseEntity.status(imported.created() ? HttpStatus.CREATED : HttpStatus.OK)
			.body(new ImportedItemView(imported.itemId(), imported.hobbySlug(), imported.created()));
	}

}
