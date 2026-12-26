package com.hobbycenter.navigation;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.configuration.MenuCatalog;
import com.hobbycenter.configuration.MenuCatalog.MenuItemDef;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.entitlements.EntitlementService.EffectiveEntitlements;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.menu.MenuCondition;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Menú compuesto (Documentacion/06 · Principios de navegación). Reglas de cada
 * entrada: visible, audiencia (ANONYMOUS / AUTHENTICATED / ALL), permiso RBAC,
 * entitlement y, en scope HOBBY, módulo habilitado en ese hobby.
 */
@RestController
@RequestMapping("/api/v1")
class NavigationController {

	private final MenuCatalog menu;

	private final HobbyCatalog hobbies;

	private final EntitlementService entitlements;

	private final ItemCatalog catalog;

	private final Map<String, MenuCondition> conditions;

	NavigationController(MenuCatalog menu, HobbyCatalog hobbies, EntitlementService entitlements,
			ItemCatalog catalog, List<MenuCondition> conditions) {
		this.conditions = conditions.stream()
			.collect(java.util.stream.Collectors.toMap(MenuCondition::route, java.util.function.Function.identity()));
		this.catalog = catalog;
		this.menu = menu;
		this.hobbies = hobbies;
		this.entitlements = entitlements;
	}

	record NavEntry(@Schema(requiredMode = REQUIRED) String id, @Schema(requiredMode = REQUIRED) String label,
			String icon, @Schema(requiredMode = REQUIRED) String route,
			@Schema(requiredMode = REQUIRED) List<NavEntry> children) {
	}

	/** Una sección del hobby (ADR-124): p. ej. un juego de cartas. */
	record HobbySectionNav(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String label,
			@Schema(requiredMode = REQUIRED) String contentType, @Schema(requiredMode = REQUIRED) String attribute,
			@Schema(requiredMode = REQUIRED, description = "Otros tipos de contenido con algo de esta sección (ADR-332)") List<String> otherTypes) {
	}

	/** Una categoría del hobby (ADR-245): una sección o un tipo de contenido. */
	record HobbyPartNav(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String label) {
	}

	/** @param sections vacío si el hobby no se divide o solo hay una; {@code parts}, igual con las categorías */
	record HobbyNav(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name,
			String icon, String color, @Schema(requiredMode = REQUIRED) List<NavEntry> items,
			@Schema(requiredMode = REQUIRED) List<HobbySectionNav> sections,
			@Schema(requiredMode = REQUIRED) List<HobbyPartNav> parts,
			@Schema(requiredMode = REQUIRED, description = "Ids de las secciones principales que eligió la administración (ADR-164); vacío = las primeras") List<String> primary,
			@Schema(requiredMode = REQUIRED, description = "No se ofrece en los menús: lo oculta la administración o aún no tiene nada (ADR-237)") boolean hidden) {
	}

	record NavigationView(@Schema(requiredMode = REQUIRED) List<NavEntry> main,
			@Schema(requiredMode = REQUIRED) List<HobbyNav> hobbies, @Schema(requiredMode = REQUIRED) List<NavEntry> user,
			@Schema(requiredMode = REQUIRED) List<NavEntry> admin, @Schema(requiredMode = REQUIRED) List<NavEntry> shop) {
	}

	/** Visitante: sin permisos ni entitlements. */
	@GetMapping("/navigation/public")
	NavigationView publicNavigation() {
		return compose(null);
	}

	@GetMapping("/me/navigation")
	NavigationView myNavigation() {
		return compose(currentViewer());
	}

	private record Viewer(UUID id, String username, java.util.Set<String> authorities, EffectiveEntitlements entitlements) {
	}

	private Viewer currentViewer() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		Jwt jwt = (Jwt) auth.getPrincipal();
		java.util.Set<String> authorities = new java.util.HashSet<>();
		for (GrantedAuthority a : auth.getAuthorities()) {
			authorities.add(a.getAuthority());
		}
		UUID id = UUID.fromString(jwt.getSubject());
		return new Viewer(id, jwt.getClaimAsString("username"), authorities, entitlements.effective(id));
	}

	private NavigationView compose(Viewer viewer) {
		List<MenuItemDef> items = menu.visibleItems();
		Predicate<MenuItemDef> allowed = def -> allowedFor(def, viewer);

		List<HobbyNav> hobbyNavs = new ArrayList<>();
		List<MenuCatalog.MenuOverride> overrides = menu.hobbyOverrides();
		java.util.Set<UUID> hidden = hobbies.hiddenHobbies();
		for (HobbySummary hobby : hobbies.activeHobbies()) {
			Predicate<MenuItemDef> inHobby = def -> "HOBBY".equals(def.scope())
					&& (def.hobbyId() == null || def.hobbyId().equals(hobby.id()))
					&& def.availableWith(hobby::moduleEnabled);
			Map<String, String> vars = Map.of(":hobby", hobby.slug());
			List<NavEntry> entries = tree(forHobby(items, overrides, hobby.id()), inHobby.and(allowed), vars);
			hobbyNavs.add(new HobbyNav(hobby.slug(), I18n.resolve(hobby.name()), hobby.icon(), hobby.color(), entries,
					sections(hobby),
					catalog.parts(hobby.id()).stream().map(p -> new HobbyPartNav(p.code(), I18n.resolve(p.label()))).toList(),
					primary(entries, overrides, hobby.id()), hidden.contains(hobby.id())));
		}

		Map<String, String> userVars = viewer == null || viewer.username() == null ? Map.of()
				: Map.of(":username", viewer.username());
		return new NavigationView(tree(items, scope("MAIN").and(allowed), userVars), hobbyNavs,
				tree(items, scope("USER").and(allowed), userVars), tree(items, scope("ADMIN").and(allowed), userVars),
				// Menú de tienda: ':shop' lo pone el cliente con la tienda activa (ADR-076)
				viewer == null ? List.of() : tree(items, scope("SHOP").and(allowed), userVars));
	}

	/** Las secciones principales que se ven (en su orden); las ocultas o sin permiso no cuentan. */
	private static List<String> primary(List<NavEntry> entries, List<MenuCatalog.MenuOverride> overrides, UUID hobbyId) {
		java.util.Set<String> chosen = new java.util.HashSet<>();
		for (MenuCatalog.MenuOverride o : overrides) {
			if (o.hobbyId().equals(hobbyId) && o.visible() && Boolean.TRUE.equals(o.primary())) {
				chosen.add(o.menuItemId().toString());
			}
		}
		return entries.stream().map(NavEntry::id).filter(chosen::contains).toList();
	}

	private List<HobbySectionNav> sections(HobbySummary hobby) {
		List<HobbySectionNav> out = catalog.sections(hobby.id())
			.stream()
			.map(s -> new HobbySectionNav(s.code(), I18n.resolve(s.label()),
					hobbies.contentType(s.contentTypeId()).map(HobbyCatalog.ContentTypeSummary::code).orElse(""),
					s.attribute(),
					s.others()
						.stream()
						.flatMap(t -> hobbies.contentType(t).stream())
						.map(HobbyCatalog.ContentTypeSummary::code)
						.toList()))
			.toList();
		return out.size() > 1 ? out : List.of();
	}

	/** Menú de un hobby con sus ajustes propios: entradas ocultas fuera, textos y orden propios. */
	private static List<MenuItemDef> forHobby(List<MenuItemDef> items, List<MenuCatalog.MenuOverride> overrides,
			UUID hobbyId) {
		Map<UUID, MenuCatalog.MenuOverride> mine = new java.util.HashMap<>();
		for (MenuCatalog.MenuOverride o : overrides) {
			if (o.hobbyId().equals(hobbyId)) {
				mine.put(o.menuItemId(), o);
			}
		}
		if (mine.isEmpty()) {
			return items;
		}
		List<MenuItemDef> out = new ArrayList<>();
		for (MenuItemDef d : items) {
			MenuCatalog.MenuOverride o = mine.get(d.id());
			if (o == null) {
				out.add(d);
			}
			else if (o.visible()) {
				out.add(new MenuItemDef(d.id(), d.parentId(), d.scope(), d.audience(), d.hobbyId(),
						o.label() != null ? o.label() : d.label(), d.icon(), d.route(), d.requiredModule(),
						d.alternativeModule(), d.requiredPermission(), d.requiredFeature(), o.sortOrder() != null ? o.sortOrder() : d.sortOrder()));
			}
		}
		return out;
	}

	private static Predicate<MenuItemDef> scope(String scope) {
		return def -> scope.equals(def.scope());
	}

	private boolean allowedFor(MenuItemDef def, Viewer viewer) {
		boolean authenticated = viewer != null;
		MenuCondition condition = conditions.get(def.route());
		if (condition != null && (!authenticated || !condition.shows(viewer.id()))) {
			return false;
		}
		if ("ANONYMOUS".equals(def.audience()) && authenticated) {
			return false;
		}
		if ("AUTHENTICATED".equals(def.audience()) && !authenticated) {
			return false;
		}
		if (def.requiredPermission() != null
				&& (!authenticated || !viewer.authorities().contains(def.requiredPermission()))) {
			return false;
		}
		if (def.requiredFeature() != null) {
			if (!authenticated) {
				return false;
			}
			EntitlementService.FeatureValue value = viewer.entitlements().features().get(def.requiredFeature());
			return value != null && value.enabled();
		}
		return true;
	}

	/** Entradas de primer nivel con sus hijos (un solo nivel de anidación). */
	private static List<NavEntry> tree(List<MenuItemDef> items, Predicate<MenuItemDef> filter,
			Map<String, String> vars) {
		List<MenuItemDef> selected = items.stream()
			.filter(filter)
			.sorted(Comparator.comparingInt(MenuItemDef::sortOrder))
			.toList();
		return selected.stream()
			.filter(d -> d.parentId() == null)
			.filter(d -> !unresolved(d.route(), vars))
			.map(d -> new NavEntry(d.id().toString(), I18n.resolve(d.label()), d.icon(), resolve(d.route(), vars),
					selected.stream()
						.filter(c -> d.id().equals(c.parentId()))
						.filter(c -> !unresolved(c.route(), vars))
						.map(c -> new NavEntry(c.id().toString(), I18n.resolve(c.label()), c.icon(),
								resolve(c.route(), vars), List.of()))
						.toList()))
			// Un grupo ('#…', no navega) sin pantallas visibles no se muestra (ADR-086)
			.filter(e -> !e.route().startsWith("#") || !e.children().isEmpty())
			.toList();
	}

	private static String resolve(String route, Map<String, String> vars) {
		String result = route;
		for (Map.Entry<String, String> var : vars.entrySet()) {
			result = result.replace(var.getKey(), var.getValue());
		}
		return result;
	}

	/**
	 * Una ruta con variables sin valor (p.ej. ':username' para un visitante) no se muestra.
	 * ':shop' se queda: la pone el cliente con la tienda activa.
	 */
	private static boolean unresolved(String route, Map<String, String> vars) {
		return resolve(route, vars).replace("/:shop", "").contains("/:");
	}

}
