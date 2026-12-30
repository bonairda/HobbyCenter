package com.hobbycenter.configuration.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.configuration.MenuCatalog.MenuOverride;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.json.JsonMapper;

/**
 * Menú de cada hobby, independiente de los demás: las entradas comunes (las de todos los
 * hobbies) y las propias del hobby se pueden ocultar, renombrar y reordenar solo en ese hobby
 * ({@code hobby_menu_overrides}); las comunes siguen siendo la plantilla de los hobbies nuevos.
 */
@RestController
@RequestMapping("/api/v1/admin")
class HobbyMenuController {

	private final JdbcClient jdbc;

	private final MenuItemRepository items;

	private final HobbyRepository hobbies;

	private final CatalogService catalog;

	private final ConfigCache cache;

	private final JsonMapper json;

	HobbyMenuController(JdbcClient jdbc, MenuItemRepository items, HobbyRepository hobbies, CatalogService catalog,
			ConfigCache cache, JsonMapper json) {
		this.jdbc = jdbc;
		this.items = items;
		this.hobbies = hobbies;
		this.catalog = catalog;
		this.cache = cache;
		this.json = json;
	}

	/**
	 * @param shared entrada común a todos los hobbies (si no, propia de este)
	 * @param label texto que se muestra en este hobby (el propio o el común)
	 * @param customLabel texto propio de este hobby; null = el común
	 * @param alternativeModule el otro módulo con el que también sale, si lo hay (ADR-312)
	 */
	record HobbyMenuEntryView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) boolean shared,
			@Schema(requiredMode = REQUIRED) Map<String, String> label, Map<String, String> customLabel, String icon,
			@Schema(requiredMode = REQUIRED) String route, String requiredModule, String alternativeModule,
			@Schema(requiredMode = REQUIRED) boolean moduleEnabled, @Schema(requiredMode = REQUIRED) int sortOrder,
			@Schema(requiredMode = REQUIRED) boolean visible,
			@Schema(requiredMode = REQUIRED, description = "Sección principal: en la barra y destacada en el inicio (ADR-164)") boolean primary) {
	}

	/**
	 * @param label null = volver al texto común; @param sortOrder null = el orden común
	 * @param primary sección principal del hobby; null = sin decidir (las primeras del orden)
	 */
	record HobbyMenuEntryRequest(@Schema(requiredMode = REQUIRED) boolean visible, Map<String, String> label,
			Integer sortOrder, Boolean primary) {
	}

	@GetMapping("/hobbies/{id}/menu")
	@PreAuthorize("hasAuthority('config.read')")
	List<HobbyMenuEntryView> listHobbyMenu(@PathVariable UUID id) {
		Hobby hobby = hobbies.findById(id).orElseThrow(() -> ApiException.notFound("Hobby"));
		Map<UUID, MenuOverride> overrides = catalog.hobbyOverrides()
			.stream()
			.filter(o -> o.hobbyId().equals(id))
			.collect(java.util.stream.Collectors.toMap(MenuOverride::menuItemId, o -> o));
		java.util.Set<String> enabled = hobby.getModules()
			.stream()
			.filter(Hobby.ModuleSetting::enabled)
			.map(Hobby.ModuleSetting::moduleCode)
			.collect(java.util.stream.Collectors.toSet());
		return items.findAll()
			.stream()
			.filter(m -> "HOBBY".equals(m.toDef().scope())
					&& (m.toDef().hobbyId() == null || m.toDef().hobbyId().equals(id)))
			.map(m -> {
				var def = m.toDef();
				MenuOverride o = overrides.get(def.id());
				Map<String, String> custom = o == null ? null : o.label();
				return new HobbyMenuEntryView(def.id(), def.hobbyId() == null, custom != null ? custom : def.label(),
						custom, def.icon(), def.route(), def.requiredModule(),
						def.alternativeModule(), def.availableWith(enabled::contains),
						o != null && o.sortOrder() != null ? o.sortOrder() : def.sortOrder(),
						m.isVisible() && (o == null || o.visible()), o != null && Boolean.TRUE.equals(o.primary()));
			})
			.sorted(Comparator.comparingInt(HobbyMenuEntryView::sortOrder))
			.toList();
	}

	record HobbyMenuOrderRequest(@NotEmpty @Size(max = 200) List<@NotNull UUID> ids) {
	}

	/** Las entradas del menú de un hobby, en este orden: solo cambia en él (ADR-381). */
	@PutMapping("/hobbies/{id}/menu/order")
	@PreAuthorize("hasAuthority('config.write')")
	@Transactional
	List<HobbyMenuEntryView> orderHobbyMenu(@PathVariable UUID id, @Valid @RequestBody HobbyMenuOrderRequest r) {
		java.util.Set<UUID> own = listHobbyMenu(id).stream()
			.map(HobbyMenuEntryView::id)
			.collect(java.util.stream.Collectors.toSet());
		if (!own.containsAll(r.ids())) {
			throw ApiException.notFound("Menu item");
		}
		for (int i = 0; i < r.ids().size(); i++) {
			jdbc.sql("""
					INSERT INTO hobby_menu_overrides (hobby_id, menu_item_id, visible, sort_order, updated_at, updated_by)
					VALUES (:hobby, :item, true, :sort, now(), :user)
					ON CONFLICT (hobby_id, menu_item_id) DO UPDATE SET sort_order = EXCLUDED.sort_order, updated_at = now(),
					  updated_by = EXCLUDED.updated_by
					""")
				.param("hobby", id)
				.param("item", r.ids().get(i))
				.param("sort", (i + 1) * 10)
				.param("user", CurrentUser.id())
				.update();
		}
		cache.evict();
		return listHobbyMenu(id);
	}

	@PutMapping("/hobbies/{id}/menu/{itemId}")
	@PreAuthorize("hasAuthority('config.write')")
	@Transactional
	List<HobbyMenuEntryView> updateHobbyMenuEntry(@PathVariable UUID id, @PathVariable UUID itemId,
			@RequestBody HobbyMenuEntryRequest r) {
		hobbies.findById(id).orElseThrow(() -> ApiException.notFound("Hobby"));
		MenuItem item = items.findById(itemId)
			.filter(m -> "HOBBY".equals(m.toDef().scope())
					&& (m.toDef().hobbyId() == null || m.toDef().hobbyId().equals(id)))
			.orElseThrow(() -> ApiException.notFound("Menu item"));
		Map<String, String> label = r.label() == null || r.label().values().stream().allMatch(v -> v == null || v.isBlank())
				? null : I18n.validate("label", r.label(), true);
		if (label != null && label.values().stream().anyMatch(v -> v.length() > 60)) {
			throw ApiException.badRequest("validation", "label: max 60 characters");
		}
		if (r.sortOrder() != null && (r.sortOrder() < 0 || r.sortOrder() > 10_000)) {
			throw ApiException.badRequest("validation", "sortOrder: 0-10000");
		}
		jdbc.sql("""
				INSERT INTO hobby_menu_overrides (hobby_id, menu_item_id, visible, label_i18n, sort_order, is_primary, updated_at, updated_by)
				VALUES (:hobby, :item, :visible, CAST(:label AS jsonb), :sort, :primary, now(), :user)
				ON CONFLICT (hobby_id, menu_item_id) DO UPDATE SET visible = EXCLUDED.visible, label_i18n = EXCLUDED.label_i18n,
				  sort_order = EXCLUDED.sort_order, is_primary = EXCLUDED.is_primary, updated_at = now(),
				  updated_by = EXCLUDED.updated_by
				""")
			.param("hobby", id)
			.param("item", item.toDef().id())
			.param("visible", r.visible())
			.param("label", label == null ? null : json.writeValueAsString(label), java.sql.Types.VARCHAR)
			.param("sort", r.sortOrder(), java.sql.Types.INTEGER)
			.param("primary", r.primary(), java.sql.Types.BOOLEAN)
			.param("user", CurrentUser.id())
			.update();
		cache.evict();
		return listHobbyMenu(id);
	}

}
