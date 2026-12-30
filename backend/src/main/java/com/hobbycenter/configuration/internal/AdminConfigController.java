package com.hobbycenter.configuration.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.AttributeValidator.ValidationError;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Administración de hobbies, módulos, tipos de contenido y schemas. */
@RestController
@RequestMapping("/api/v1/admin")
class AdminConfigController {

	private final HobbyAdminService service;

	private final com.hobbycenter.configuration.HobbyCatalog catalog;

	AdminConfigController(HobbyAdminService service, com.hobbycenter.configuration.HobbyCatalog catalog) {
		this.catalog = catalog;
		this.service = service;
	}

	// --- DTOs -------------------------------------------------------------------

	record HobbyRequest(@NotNull String slug, @NotNull Map<String, String> name, Map<String, String> description,
			String icon, String color, int sortOrder) {

		HobbyAdminService.HobbyData data() {
			return new HobbyAdminService.HobbyData(name, description, icon, color, sortOrder);
		}

	}

	record ModuleSettingView(@Schema(requiredMode = REQUIRED) String code,
			@Schema(requiredMode = REQUIRED) boolean enabled, @Schema(requiredMode = REQUIRED) Map<String, Object> config,
			String requiredFeature) {
	}

	record AdminHobbyView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String slug,
			@Schema(requiredMode = REQUIRED) Map<String, String> name,
			@Schema(requiredMode = REQUIRED) Map<String, String> description, String icon, String color,
			@Schema(requiredMode = REQUIRED) String status, @Schema(requiredMode = REQUIRED) int sortOrder,
			@Schema(requiredMode = REQUIRED) List<ModuleSettingView> modules,
			@Schema(requiredMode = REQUIRED) int version,
			@Schema(requiredMode = REQUIRED) Hobby.Visibility visibility,
			@Schema(requiredMode = REQUIRED, description = "No se ofrece ahora: oculto a mano o sin nada publicado") boolean hidden) {

		static AdminHobbyView of(Hobby h, java.util.Set<UUID> hidden) {
			List<ModuleSettingView> modules = h.getModules()
				.stream()
				.map(m -> new ModuleSettingView(m.moduleCode(), m.enabled(), m.config(), m.requiredFeature()))
				.sorted(java.util.Comparator.comparing(ModuleSettingView::code))
				.toList();
			return new AdminHobbyView(h.getId(), h.getSlug(), h.getNameI18n(), h.getDescriptionI18n(), h.getIcon(),
					h.getColor(), h.getStatus().name(), h.getSortOrder(), modules, h.getVersion(),
					h.getVisibility(), hidden.contains(h.getId()));
		}

	}

	record ModuleRequest(boolean enabled, Map<String, Object> config, String requiredFeature) {
	}

	record ModuleCatalogView(@Schema(requiredMode = REQUIRED) String code,
			@Schema(requiredMode = REQUIRED) Map<String, String> name, @Schema(requiredMode = REQUIRED) boolean available,
			String availableIn) {
	}

	/** @param sellable se puede anunciar en el mercado (null = sí, si es coleccionable) */
	record ContentTypeRequest(String code, @NotNull Map<String, String> name, String icon, boolean collectible,
			boolean trackable, Boolean sellable, int sortOrder) {

		HobbyAdminService.ContentTypeData data() {
			return new HobbyAdminService.ContentTypeData(name, icon, collectible, trackable,
					sellable == null || sellable, sortOrder);
		}

	}

	record AdminContentTypeView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) UUID hobbyId,
			@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) Map<String, String> name,
			String icon, @Schema(requiredMode = REQUIRED) boolean collectible,
			@Schema(requiredMode = REQUIRED) boolean trackable, UUID currentSchemaId,
			@Schema(requiredMode = REQUIRED) int sortOrder, @Schema(requiredMode = REQUIRED) boolean sellable,
			Map<String, String> setGrouping) {

		static AdminContentTypeView of(ContentType t) {
			return new AdminContentTypeView(t.getId(), t.getHobbyId(), t.getCode(), t.getNameI18n(), t.getIcon(),
					t.isCollectible(), t.isTrackable(), t.getCurrentSchemaId(), t.getSortOrder(), t.isSellable(),
					t.getSetGrouping());
		}

	}

	record SchemaView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) UUID contentTypeId,
			@Schema(requiredMode = REQUIRED) int version, @Schema(requiredMode = REQUIRED) String status,
			Instant publishedAt, @Schema(requiredMode = REQUIRED) List<AttributeDef> attributes,
			@Schema(requiredMode = REQUIRED) int lockVersion) {

		static SchemaView of(ContentSchema s) {
			return new SchemaView(s.getId(), s.getContentTypeId(), s.getSchemaVersion(), s.getStatus().name(),
					s.getPublishedAt(), s.toDefs(), s.getLockVersion());
		}

	}

	record UpdateSchemaRequest(@NotNull @Valid List<AttributeDef> attributes) {
	}

	record ValidateValuesRequest(Map<String, Object> values) {
	}

	record ValidateValuesResponse(@Schema(requiredMode = REQUIRED) boolean valid,
			@Schema(requiredMode = REQUIRED) List<ValidationError> errors) {
	}

	// --- Hobbies ----------------------------------------------------------------

	@GetMapping("/hobbies")
	@PreAuthorize("hasAuthority('config.read')")
	List<AdminHobbyView> listHobbies() {
		java.util.Set<UUID> hidden = catalog.hiddenHobbies();
		return service.listHobbies().stream().map(h -> AdminHobbyView.of(h, hidden)).toList();
	}

	record HobbyOrderRequest(@NotEmpty @Size(max = 500) List<@NotNull UUID> ids) {
	}

	/** Todos los hobbies, en el orden en que salen en los menús (ADR-381). */
	@PutMapping("/hobbies/order")
	@PreAuthorize("hasAuthority('config.write')")
	List<AdminHobbyView> orderHobbies(@Valid @RequestBody HobbyOrderRequest request) {
		java.util.Set<UUID> hidden = catalog.hiddenHobbies();
		return service.order(request.ids()).stream().map(h -> AdminHobbyView.of(h, hidden)).toList();
	}

	@PostMapping("/hobbies")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('config.write')")
	AdminHobbyView createHobby(@Valid @RequestBody HobbyRequest request) {
		return view(service.createHobby(request.slug(), request.data()));
	}

	@GetMapping("/hobbies/{id}")
	@PreAuthorize("hasAuthority('config.read')")
	AdminHobbyView getHobby(@PathVariable UUID id) {
		return view(service.hobby(id));
	}

	@PutMapping("/hobbies/{id}")
	@PreAuthorize("hasAuthority('config.write')")
	AdminHobbyView updateHobby(@PathVariable UUID id, @Valid @RequestBody HobbyRequest request) {
		return view(service.updateHobby(id, request.data()));
	}

	@DeleteMapping("/hobbies/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('config.write')")
	void deleteHobby(@PathVariable UUID id) {
		service.deleteHobby(id);
	}

	@PostMapping("/hobbies/{id}/activate")
	@PreAuthorize("hasAuthority('config.write')")
	AdminHobbyView activateHobby(@PathVariable UUID id) {
		return view(service.activate(id));
	}

	record HobbyVisibilityRequest(@NotNull Hobby.Visibility visibility) {
	}

	/** Si se ofrece en menús, filtros y Explorar (ADR-237). */
	@PutMapping("/hobbies/{id}/visibility")
	@PreAuthorize("hasAuthority('config.write')")
	AdminHobbyView changeHobbyVisibility(@PathVariable UUID id, @Valid @RequestBody HobbyVisibilityRequest request) {
		return view(service.changeVisibility(id, request.visibility()));
	}

	private AdminHobbyView view(Hobby hobby) {
		return AdminHobbyView.of(hobby, catalog.hiddenHobbies());
	}

	@PostMapping("/hobbies/{id}/archive")
	@PreAuthorize("hasAuthority('config.write')")
	AdminHobbyView archiveHobby(@PathVariable UUID id) {
		return view(service.archive(id));
	}

	@GetMapping("/modules")
	@PreAuthorize("hasAuthority('config.read')")
	List<ModuleCatalogView> listModules() {
		return service.modules()
			.stream()
			.map(m -> new ModuleCatalogView(m.code(), m.name(), m.available(), m.availableIn()))
			.toList();
	}

	@PutMapping("/hobbies/{id}/modules/{code}")
	@PreAuthorize("hasAuthority('config.write')")
	AdminHobbyView setHobbyModule(@PathVariable UUID id, @PathVariable String code,
			@RequestBody ModuleRequest request) {
		return view(service.setModule(id, code, request.enabled(), request.config(),
				request.requiredFeature()));
	}

	// --- Tipos de contenido -----------------------------------------------------

	@GetMapping("/hobbies/{id}/content-types")
	@PreAuthorize("hasAuthority('config.read')")
	List<AdminContentTypeView> listContentTypes(@PathVariable UUID id) {
		return service.contentTypes(id).stream().map(AdminContentTypeView::of).toList();
	}

	@PostMapping("/hobbies/{id}/content-types")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('config.write')")
	AdminContentTypeView createContentType(@PathVariable UUID id, @Valid @RequestBody ContentTypeRequest request) {
		return AdminContentTypeView.of(service.createContentType(id, request.code(), request.data()));
	}

	@GetMapping("/content-types/{id}")
	@PreAuthorize("hasAuthority('config.read')")
	AdminContentTypeView getContentType(@PathVariable UUID id) {
		return AdminContentTypeView.of(service.contentType(id));
	}

	@PutMapping("/content-types/{id}")
	@PreAuthorize("hasAuthority('config.write')")
	AdminContentTypeView updateContentType(@PathVariable UUID id, @Valid @RequestBody ContentTypeRequest request) {
		return AdminContentTypeView.of(service.updateContentType(id, request.data()));
	}

	/**
	 * Qué atributos del tipo forman sets (ADR-116): {@code key}, {@code name}, {@code number},
	 * {@code rarity} y {@code group}. Sin {@code key}, el tipo deja de tener sets.
	 */
	@PutMapping("/content-types/{id}/set-grouping")
	@PreAuthorize("hasAuthority('config.write')")
	AdminContentTypeView updateContentTypeSetGrouping(@PathVariable UUID id, @RequestBody Map<String, String> grouping) {
		return AdminContentTypeView.of(service.updateSetGrouping(id, grouping));
	}

	@DeleteMapping("/content-types/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('config.write')")
	void deleteContentType(@PathVariable UUID id) {
		service.deleteContentType(id);
	}

	// --- Schemas ----------------------------------------------------------------

	@GetMapping("/content-types/{id}/schemas")
	@PreAuthorize("hasAuthority('config.read')")
	List<SchemaView> listSchemas(@PathVariable UUID id) {
		return service.schemas(id).stream().map(SchemaView::of).toList();
	}

	@PostMapping("/content-types/{id}/schemas")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('config.write')")
	SchemaView createDraftSchema(@PathVariable UUID id) {
		return SchemaView.of(service.createDraft(id));
	}

	@GetMapping("/schemas/{id}")
	@PreAuthorize("hasAuthority('config.read')")
	SchemaView getSchema(@PathVariable UUID id) {
		return SchemaView.of(service.schema(id));
	}

	@PutMapping("/schemas/{id}")
	@PreAuthorize("hasAuthority('config.write')")
	SchemaView updateDraftSchema(@PathVariable UUID id, @Valid @RequestBody UpdateSchemaRequest request) {
		return SchemaView.of(service.updateDraft(id, request.attributes()));
	}

	@DeleteMapping("/schemas/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('config.write')")
	void discardDraftSchema(@PathVariable UUID id) {
		service.discardDraft(id);
	}

	@PostMapping("/schemas/{id}/publish")
	@PreAuthorize("hasAuthority('config.write')")
	SchemaView publishSchema(@PathVariable UUID id) {
		return SchemaView.of(service.publish(id));
	}

	@PostMapping("/schemas/{id}/validate")
	@PreAuthorize("hasAuthority('config.read')")
	ValidateValuesResponse validateSchemaValues(@PathVariable UUID id, @RequestBody ValidateValuesRequest request) {
		List<ValidationError> errors = service.validateValues(id, request.values());
		return new ValidateValuesResponse(errors.isEmpty(), errors);
	}

}
