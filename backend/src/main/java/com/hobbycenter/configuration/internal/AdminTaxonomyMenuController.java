package com.hobbycenter.configuration.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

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

import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** Administración de categorías, tags, menús y ajustes del sistema. */
@RestController
@RequestMapping("/api/v1/admin")
class AdminTaxonomyMenuController {

	private final TaxonomyAdminService taxonomy;

	private final MenuAdminService menu;

	private final SettingsService settings;

	AdminTaxonomyMenuController(TaxonomyAdminService taxonomy, MenuAdminService menu, SettingsService settings) {
		this.taxonomy = taxonomy;
		this.menu = menu;
		this.settings = settings;
	}

	// --- Categorías y tags ------------------------------------------------------

	record CategoryRequest(UUID parentId, @NotNull String slug, @NotNull Map<String, String> name, int sortOrder) {

		TaxonomyAdminService.CategoryData data() {
			return new TaxonomyAdminService.CategoryData(parentId, slug, name, sortOrder);
		}

	}

	record AdminCategoryView(@Schema(requiredMode = REQUIRED) UUID id, UUID parentId,
			@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) Map<String, String> name,
			@Schema(requiredMode = REQUIRED) int sortOrder) {

		static AdminCategoryView of(Category c) {
			return new AdminCategoryView(c.getId(), c.getParentId(), c.getSlug(), c.getNameI18n(), c.getSortOrder());
		}

	}

	record TagRequest(@NotNull String slug, @NotNull Map<String, String> name) {
	}

	record AdminTagView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String slug,
			@Schema(requiredMode = REQUIRED) Map<String, String> name) {

		static AdminTagView of(Tag t) {
			return new AdminTagView(t.getId(), t.getSlug(), t.getNameI18n());
		}

	}

	@GetMapping("/hobbies/{id}/categories")
	@PreAuthorize("hasAuthority('config.read')")
	List<AdminCategoryView> listCategories(@PathVariable UUID id) {
		return taxonomy.categories(id).stream().map(AdminCategoryView::of).toList();
	}

	@PostMapping("/hobbies/{id}/categories")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('config.write')")
	AdminCategoryView createCategory(@PathVariable UUID id, @Valid @RequestBody CategoryRequest request) {
		return AdminCategoryView.of(taxonomy.createCategory(id, request.data()));
	}

	@PutMapping("/categories/{id}")
	@PreAuthorize("hasAuthority('config.write')")
	AdminCategoryView updateCategory(@PathVariable UUID id, @Valid @RequestBody CategoryRequest request) {
		return AdminCategoryView.of(taxonomy.updateCategory(id, request.data()));
	}

	@DeleteMapping("/categories/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('config.write')")
	void deleteCategory(@PathVariable UUID id) {
		taxonomy.deleteCategory(id);
	}

	@GetMapping("/hobbies/{id}/tags")
	@PreAuthorize("hasAuthority('config.read')")
	List<AdminTagView> listTags(@PathVariable UUID id) {
		return taxonomy.tags(id).stream().map(AdminTagView::of).toList();
	}

	@PostMapping("/hobbies/{id}/tags")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('config.write')")
	AdminTagView createTag(@PathVariable UUID id, @Valid @RequestBody TagRequest request) {
		return AdminTagView.of(taxonomy.createTag(id, request.slug(), request.name()));
	}

	@DeleteMapping("/tags/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('config.write')")
	void deleteTag(@PathVariable UUID id) {
		taxonomy.deleteTag(id);
	}

	// --- Menús ------------------------------------------------------------------

	record MenuItemRequest(UUID parentId, @NotNull String scope, String audience, UUID hobbyId,
			@NotNull Map<String, String> label, String icon, @NotNull String route, String requiredModule,
			String requiredPermission, String requiredFeature, int sortOrder, boolean visible) {

		MenuItem.Data data() {
			return new MenuItem.Data(parentId, scope, audience, hobbyId, label, icon, route, requiredModule,
					requiredPermission, requiredFeature, sortOrder, visible);
		}

	}

	record AdminMenuItemView(@Schema(requiredMode = REQUIRED) UUID id, UUID parentId,
			@Schema(requiredMode = REQUIRED) String scope, @Schema(requiredMode = REQUIRED) String audience, UUID hobbyId,
			@Schema(requiredMode = REQUIRED) Map<String, String> label, String icon,
			@Schema(requiredMode = REQUIRED) String route, String requiredModule, String requiredPermission,
			String requiredFeature, @Schema(requiredMode = REQUIRED) int sortOrder,
			@Schema(requiredMode = REQUIRED) boolean visible) {

		static AdminMenuItemView of(MenuItem m) {
			return new AdminMenuItemView(m.getId(), m.getParentId(), m.getScope(), m.getAudience(), m.getHobbyId(),
					m.getLabelI18n(), m.getIcon(), m.getRoute(), m.getRequiredModule(), m.getRequiredPermission(),
					m.getRequiredFeature(), m.getSortOrder(), m.isVisible());
		}

	}

	record MenuOrderEntry(@NotNull UUID id, int sortOrder) {
	}

	@GetMapping("/menu-items")
	@PreAuthorize("hasAuthority('config.read')")
	List<AdminMenuItemView> listMenuItems() {
		return menu.list().stream().map(AdminMenuItemView::of).toList();
	}

	@PostMapping("/menu-items")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('config.write')")
	AdminMenuItemView createMenuItem(@Valid @RequestBody MenuItemRequest request) {
		return AdminMenuItemView.of(menu.create(request.data()));
	}

	@PutMapping("/menu-items/{id}")
	@PreAuthorize("hasAuthority('config.write')")
	AdminMenuItemView updateMenuItem(@PathVariable UUID id, @Valid @RequestBody MenuItemRequest request) {
		return AdminMenuItemView.of(menu.update(id, request.data()));
	}

	@DeleteMapping("/menu-items/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('config.write')")
	void deleteMenuItem(@PathVariable UUID id) {
		menu.delete(id);
	}

	@PutMapping("/menu-items/order")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('config.write')")
	void reorderMenuItems(@Valid @RequestBody List<MenuOrderEntry> order) {
		menu.reorder(order.stream().collect(Collectors.toMap(MenuOrderEntry::id, MenuOrderEntry::sortOrder)));
	}

	// --- Ajustes del sistema -----------------------------------------------------

	/** @param definition tipo, grupo y límites (null si ningún módulo lo declara) */
	record SettingView(@Schema(requiredMode = REQUIRED) String key, Object value, String description,
			com.hobbycenter.shared.admin.SettingDefinitions.SettingDefinition definition, java.time.Instant updatedAt,
			String updatedBy) {
	}

	record SettingChangeView(@Schema(requiredMode = REQUIRED) UUID id, Object oldValue, Object newValue,
			String changedBy, @Schema(requiredMode = REQUIRED) java.time.Instant changedAt) {
	}

	record RevertSettingRequest(UUID changeId) {
	}

	private SettingView view(SettingsService.Setting s) {
		return new SettingView(s.key(), s.value(), s.description(), s.definition(), s.updatedAt(), s.updatedBy());
	}

	record SettingRequest(Object value) {
	}

	@GetMapping("/system-settings")
	@PreAuthorize("hasAuthority('config.read')")
	List<SettingView> listSystemSettings() {
		return settings.list().stream().map(this::view).toList();
	}

	/** Últimos 50 cambios de un ajuste. */
	@GetMapping("/system-settings/{key}/history")
	@PreAuthorize("hasAuthority('config.read')")
	List<SettingChangeView> listSystemSettingHistory(@PathVariable String key) {
		return settings.history(key)
			.stream()
			.map(c -> new SettingChangeView(c.id(), c.oldValue(), c.newValue(), c.changedBy(), c.changedAt()))
			.toList();
	}

	/** Volver al valor anterior a un cambio del historial. */
	@org.springframework.web.bind.annotation.PostMapping("/system-settings/{key}/revert")
	@PreAuthorize("hasAuthority('config.settings.write')")
	SettingView revertSystemSetting(@PathVariable String key, @RequestBody RevertSettingRequest request) {
		return view(settings.revert(key, request.changeId(), CurrentUser.id()));
	}

	@PutMapping("/system-settings/{key}")
	@PreAuthorize("hasAuthority('config.settings.write')")
	SettingView updateSystemSetting(@PathVariable String key, @RequestBody SettingRequest request) {
		return view(settings.put(key, request.value(), CurrentUser.id()));
	}

}
