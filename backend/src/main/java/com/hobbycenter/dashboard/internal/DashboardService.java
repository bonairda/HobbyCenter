package com.hobbycenter.dashboard.internal;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.TrackingStates;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.configuration.WidgetCatalog;
import com.hobbycenter.configuration.WidgetCatalog.Theme;
import com.hobbycenter.configuration.WidgetCatalog.WidgetDefinition;
import com.hobbycenter.dashboard.internal.DashboardDtos.CreateDashboardRequest;
import com.hobbycenter.dashboard.internal.DashboardDtos.DashboardRequest;
import com.hobbycenter.dashboard.internal.DashboardDtos.DashboardSummaryView;
import com.hobbycenter.dashboard.internal.DashboardDtos.DashboardView;
import com.hobbycenter.dashboard.internal.DashboardDtos.DashboardWidgetView;
import com.hobbycenter.dashboard.internal.DashboardDtos.SharedDashboardView;
import com.hobbycenter.dashboard.internal.DashboardDtos.StatusCountView;
import com.hobbycenter.dashboard.internal.DashboardDtos.ThemeOptionView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetDataView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetOptionView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetPlacement;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetPreviewRequest;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetState;
import com.hobbycenter.dashboard.internal.DashboardTemplate.Slot;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.HobbyCount;

/** Dashboards del usuario: alta (vacío o desde plantilla), edición del layout, por defecto y vista pública. */
@Service
@Transactional
class DashboardService {

	static final String MAX_DASHBOARDS = "dashboard.max_dashboards";

	static final String HOME_TEMPLATE = "HOME";

	private final DashboardRepository dashboards;

	private final DashboardTemplateRepository templates;

	private final WidgetRules rules;

	private final WidgetCatalog catalog;

	private final WidgetDataService data;

	private final HobbyCatalog hobbies;

	private final EntitlementService entitlements;

	private final UserDirectory users;

	private final CollectionInsights insights;

	private final Clock clock;

	private final WidgetScopes scopes;

	private final DashboardRatings ratings;

	DashboardService(DashboardRepository dashboards, DashboardTemplateRepository templates, WidgetRules rules,
			WidgetCatalog catalog, WidgetDataService data, HobbyCatalog hobbies, EntitlementService entitlements,
			UserDirectory users, CollectionInsights insights, Clock clock,
			WidgetScopes scopes, DashboardRatings ratings) {
		this.ratings = ratings;
		this.scopes = scopes;
		this.dashboards = dashboards;
		this.templates = templates;
		this.rules = rules;
		this.catalog = catalog;
		this.data = data;
		this.hobbies = hobbies;
		this.entitlements = entitlements;
		this.users = users;
		this.insights = insights;
		this.clock = clock;
	}

	// --- Mis dashboards -------------------------------------------------------------

	@Transactional(readOnly = true)
	List<DashboardSummaryView> myDashboards(UUID userId) {
		return dashboards.findByUser(userId).stream().map(this::summary).toList();
	}

	DashboardView create(UUID userId, CreateDashboardRequest r) {
		if (r.copyOf() != null) {
			// Una copia por panel y persona, también con dos pulsaciones a la vez (ADR-263)
			dashboards.lock("dashboard|" + userId);
			Optional<Dashboard> copy = dashboards.findCopies(userId, List.of(r.copyOf())).stream().findFirst();
			if (copy.isPresent()) {
				return view(copy.get(), owner(userId), true);
			}
		}
		entitlements.requireBelowLimit(userId, MAX_DASHBOARDS, dashboards.countByUser(userId));
		DashboardTemplate template = r.templateId() == null ? null
				: templates.findById(r.templateId())
					.filter(t -> t.isPublic() || userId.equals(t.getAuthorUserId()))
					.orElseThrow(() -> ApiException.notFound("Template"));
		String part = scopes.require(r.hobby(), r.part()).partCode();
		HobbySummary hobby = hobby(r.hobby());
		if (r.copyOf() != null) {
			Dashboard source = visible(r.copyOf(), Optional.of(userId));
			if (hobby == null && source.getHobbyId() != null) {
				hobby = activeHobby(source.getHobbyId()).orElse(null);
				part = hobby == null ? null : source.getPart();
			}
			Dashboard copy = new Dashboard(userId, r.name().trim(), hobby == null ? null : hobby.id(), null);
			copy.setPart(part);
			copy.setCopiedFrom(source.getId());
			copySlots(userId, copy, hobby, TemplateService.slots(source));
			if (dashboards.countByUser(userId) == 0) {
				copy.setDefault(true);
			}
			dashboards.saveAndFlush(copy);
			return view(copy, owner(userId), true);
		}
		if (hobby == null && template != null && template.getHobbyId() != null) {
			hobby = activeHobby(template.getHobbyId()).orElse(null);
		}
		Dashboard dashboard = instantiate(userId, r.name().trim(), hobby, template);
		dashboard.setPart(part);
		if (dashboards.countByUser(userId) == 0) {
			dashboard.setDefault(true);
		}
		dashboards.saveAndFlush(dashboard);
		return view(dashboard, owner(userId), true);
	}

	/**
	 * Dashboard de inicio: el marcado por defecto; si no hay, el primero; si el usuario no
	 * tiene ninguno, se crea desde la plantilla HOME (sin contar para el límite).
	 */
	DashboardView defaultDashboard(UUID userId) {
		List<Dashboard> mine = dashboards.findByUser(userId);
		if (mine.isEmpty()) {
			// Dos pestañas o el móvil a la vez, recién registrado: la segunda se queda con el de la primera
			dashboards.lock("dashboard|" + userId);
			mine = dashboards.findByUser(userId);
		}
		Dashboard dashboard;
		if (mine.isEmpty()) {
			DashboardTemplate home = templates.findByCode(HOME_TEMPLATE).orElse(null);
			dashboard = instantiate(userId, home == null ? "Inicio" : I18n.resolve(home.getNameI18n()), null, home);
			dashboard.setDefault(true);
			dashboards.saveAndFlush(dashboard);
		}
		else {
			dashboard = mine.get(0);
			if (!dashboard.isDefault()) {
				dashboard.setDefault(true);
				dashboards.saveAndFlush(dashboard);
			}
		}
		return view(dashboard, owner(userId), true);
	}

	@Transactional(readOnly = true)
	DashboardView myDashboard(UUID userId, UUID id) {
		return view(own(userId, id), owner(userId), true);
	}

	/** Guarda nombre, ámbito, visibilidad, tema y el layout completo. */
	DashboardView save(UUID userId, UUID id, DashboardRequest r) {
		Dashboard dashboard = own(userId, id);
		if (r.version() != null && r.version() != dashboard.getVersion()) {
			throw ApiException.conflict("version-conflict", "The resource was modified by someone else");
		}
		WidgetScopes.Scope scope = scopes.require(r.hobby(), r.part());
		HobbySummary hobby = scope.hobby();
		String theme = rules.requireTheme(userId, r.theme());
		dashboard.update(r.name().trim(), hobby == null ? null : hobby.id(), scope.partCode(),
				r.visibility() == null ? Dashboard.Visibility.PRIVATE : r.visibility(), theme);
		placeWidgets(userId, dashboard, hobby, r.widgets());
		if (r.isDefault() && !dashboard.isDefault()) {
			dashboards.findByUser(userId).stream().filter(Dashboard::isDefault).forEach(d -> d.setDefault(false));
			dashboards.flush();
			dashboard.setDefault(true);
		}
		dashboard.touch(clock.instant());
		dashboards.saveAndFlush(dashboard);
		return view(dashboard, owner(userId), true);
	}

	void delete(UUID userId, UUID id) {
		own(userId, id).markDeleted(clock.instant());
	}

	// --- Público --------------------------------------------------------------------

	/** Dashboard propio, o público de un perfil público. */
	@Transactional(readOnly = true)
	DashboardView publicDashboard(UUID id, Optional<UUID> viewer) {
		Dashboard dashboard = visible(id, viewer);
		PublicUser owner = owner(dashboard.getUserId());
		return view(dashboard, owner, viewer.orElse(null));
	}

	/**
	 * Los de otras personas que se pueden ver y copiar (ADR-200), los mejor valorados o los últimos
	 * cambiados primero (ADR-262); con {@code hobbySlug} o {@code username}, solo los suyos.
	 */
	@Transactional(readOnly = true)
	List<SharedDashboardView> sharedDashboards(UUID userId, String hobbySlug, String username, DashboardRatings.Sort sort) {
		boolean home = HobbyCount.GENERAL.equals(hobbySlug);
		HobbySummary only = home ? null : hobby(hobbySlug);
		UUID ownerId = username == null || username.isBlank() ? null
				: users.byUsername(username).orElseThrow(() -> ApiException.notFound("User")).id();
		List<UUID> ids = ratings.shared(userId, only == null ? null : only.id(), home, ownerId, sort);
		Map<UUID, Dashboard> found = new HashMap<>();
		dashboards.findAllById(ids).forEach(d -> found.put(d.getId(), d));
		Map<UUID, PublicUser> owners = users.byIds(found.values().stream().map(Dashboard::getUserId).distinct().toList());
		Map<UUID, DashboardDtos.DashboardRatingView> rated = ratings.of(ids, userId);
		Map<UUID, UUID> copies = copies(userId, ids);
		Set<UUID> viewable = users.viewable(owners.values(), userId);
		return ids.stream()
			.map(found::get)
			.filter(d -> viewable.contains(d.getUserId()))
			.limit(30)
			.map(d -> {
				PublicUser owner = owners.get(d.getUserId());
				DashboardSummaryView s = summary(d);
				return new SharedDashboardView(d.getId(), d.getName(), s.hobby(), s.hobbyName(), owner.username(),
						displayName(owner),
						d.getWidgets().stream().map(w -> widgetName(w.getWidgetCode())).distinct().toList(),
						rated.getOrDefault(d.getId(), DashboardRatings.NONE), copies.get(d.getId()));
			})
			.toList();
	}

	/** Quién tiene paneles públicos, por nombre. */
	@Transactional(readOnly = true)
	List<DashboardDtos.SharedDashboardOwnerView> sharedDashboardOwners(UUID userId, String hobbySlug) {
		boolean home = HobbyCount.GENERAL.equals(hobbySlug);
		HobbySummary only = home ? null : hobby(hobbySlug);
		Map<UUID, Integer> counts = ratings.owners(userId, only == null ? null : only.id(), home);
		Map<UUID, PublicUser> owners = users.byIds(List.copyOf(counts.keySet()));
		Set<UUID> viewable = users.viewable(owners.values(), userId);
		return owners.values()
			.stream()
			.filter(u -> viewable.contains(u.id()))
			.map(u -> new DashboardDtos.SharedDashboardOwnerView(u.username(), displayName(u), counts.get(u.id())))
			.sorted(java.util.Comparator.comparing(DashboardDtos.SharedDashboardOwnerView::displayName,
					String.CASE_INSENSITIVE_ORDER))
			.toList();
	}

	/** Valora un panel público de otra persona; {@code stars} null quita la valoración. */
	DashboardDtos.DashboardRatingView rate(UUID userId, UUID id, Integer stars) {
		Dashboard dashboard = visible(id, Optional.of(userId));
		if (dashboard.getUserId().equals(userId)) {
			throw ApiException.unprocessable("own-dashboard", "You cannot rate your own dashboard");
		}
		if (stars == null) {
			ratings.clear(id, userId);
		}
		else {
			ratings.rate(id, userId, stars);
		}
		return ratings.of(List.of(id), userId).getOrDefault(id, DashboardRatings.NONE);
	}

	private static String displayName(PublicUser user) {
		return user.displayName() == null ? user.username() : user.displayName();
	}

	private String widgetName(String code) {
		return rules.definition(code).map(def -> I18n.resolve(def.name())).filter(Objects::nonNull).orElse(code);
	}

	@Transactional(readOnly = true)
	List<DashboardSummaryView> userDashboards(String username, Optional<UUID> viewer) {
		PublicUser user = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		if (!users.canSee(user, viewer.orElse(null), true)) {
			throw ApiException.forbidden("private-content", "This section is private");
		}
		boolean own = user.id().equals(viewer.orElse(null));
		return dashboards.findByUser(user.id())
			.stream()
			.filter(d -> own || d.getVisibility() == Dashboard.Visibility.PUBLIC)
			.map(this::summary)
			.toList();
	}

	@Transactional(readOnly = true)
	WidgetDataView widgetData(UUID dashboardId, UUID widgetId, String hobby, String part, boolean mine,
			Optional<UUID> viewer) {
		Dashboard dashboard = visible(dashboardId, viewer);
		DashboardWidget widget = dashboard.getWidgets()
			.stream()
			.filter(w -> w.getId().equals(widgetId))
			.findFirst()
			.orElseThrow(() -> ApiException.notFound("Widget"));
		PublicUser owner = owner(mine ? viewer.orElse(dashboard.getUserId()) : dashboard.getUserId());
		Optional<WidgetDefinition> def = rules.definition(widget.getWidgetCode());
		if (def.isEmpty()) {
			return WidgetDataView.empty(widget.getWidgetCode(), WidgetState.UNAVAILABLE);
		}
		WidgetScopes.Scope scope = WidgetScopes.within(
				scopes.of(dashboard, dashboard.getWidgets()).get(dashboard.getWidgets().indexOf(widget)),
				scopes.require(hobby, part));
		return data.data(def.get(), widget.getConfig(), owner, viewer.orElse(null), !owner.id().equals(viewer.orElse(null)),
				scope);
	}

	/** Datos de un widget aún sin guardar (editor), siempre con los datos del propio usuario. */
	@Transactional(readOnly = true)
	WidgetDataView preview(UUID userId, WidgetPreviewRequest r) {
		WidgetScopes.Scope scope = scopes.require(r.hobby(), r.part());
		WidgetDefinition def = rules.definition(r.widget())
			.orElseThrow(() -> ApiException.badRequest("validation", "Unknown widget: " + r.widget()));
		return data.data(def, WidgetRules.cleanConfig(def, r.config()), owner(userId), userId, false, scope);
	}

	// --- Catálogo para el editor ----------------------------------------------------

	@Transactional(readOnly = true)
	List<WidgetOptionView> widgetOptions(UUID userId, String hobbySlug) {
		HobbySummary hobby = hobby(hobbySlug);
		return catalog.widgets()
			.stream()
			.filter(WidgetDefinition::active)
			.map(w -> {
				WidgetRules.Unavailable reason = rules.check(userId, w, hobby);
				return new WidgetOptionView(w.code(), I18n.resolve(w.name()), w.moduleCode(), w.configSchema(),
						w.defaultW(), w.defaultH(), w.minW(), w.minH(), reason == null ? null : reason.name());
			})
			.toList();
	}

	@Transactional(readOnly = true)
	List<StatusCountView> trackingStates(String hobbySlug, String part) {
		WidgetScopes.Scope scope = scopes.require(hobbySlug, part);
		HobbySummary hobby = scope.hobby();
		List<StatusCountView> states = new ArrayList<>();
		if (hobby == null) {
			// Lo que enseña si no se elige nada: todo lo que está en curso (ADR-180)
			states.add(new StatusCountView(TrackingStates.IN_PROGRESS,
					I18n.resolve(Map.of("es", "Todo lo que tengo en curso", "en", "Everything in progress")), 0));
		}
		insights.trackingStates(hobby == null ? null : hobby.id(), scope.partCode())
			.forEach(s -> states.add(new StatusCountView(s.code(), I18n.resolve(s.label()), 0)));
		return states;
	}

	@Transactional(readOnly = true)
	List<ThemeOptionView> themeOptions(UUID userId) {
		return catalog.themes()
			.stream()
			.filter(Theme::active)
			.map(t -> new ThemeOptionView(t.code(), I18n.resolve(t.name()), accent(t), rules.themeUsable(userId, t)))
			.toList();
	}

	// --- Internos -------------------------------------------------------------------

	/** Copia los widgets de la plantilla que el usuario puede usar en ese ámbito. */
	private Dashboard instantiate(UUID userId, String name, HobbySummary hobby, DashboardTemplate template) {
		Dashboard dashboard = new Dashboard(userId, name, hobby == null ? null : hobby.id(),
				template == null ? null : template.getId());
		if (template != null) {
			copySlots(userId, dashboard, hobby, template.layout());
		}
		return dashboard;
	}

	private void copySlots(UUID userId, Dashboard dashboard, HobbySummary hobby, List<Slot> layout) {
		List<WidgetPlacement> slots = new ArrayList<>();
		for (Slot slot : layout) {
			rules.definition(slot.widget())
				.filter(def -> rules.check(userId, def, hobby) == null)
				.ifPresent(def -> slots.add(new WidgetPlacement(null, def.code(), slot.w(), slot.h(), slot.config())));
		}
		placeWidgets(userId, dashboard, hobby, slots);
	}

	/**
	 * Sustituye los widgets por los indicados (conserva los que traen id), valida cada
	 * uno y recalcula sus posiciones (ADR-039).
	 */
	private void placeWidgets(UUID userId, Dashboard dashboard, HobbySummary hobby, List<WidgetPlacement> placements) {
		Map<UUID, DashboardWidget> existing = new HashMap<>();
		dashboard.getWidgets().forEach(w -> existing.put(w.getId(), w));
		Set<UUID> seen = new HashSet<>();
		List<DashboardWidget> next = new ArrayList<>();
		List<GridLayout.Size> sizes = new ArrayList<>();
		List<Map<String, Object>> configs = new ArrayList<>();
		for (WidgetPlacement p : placements) {
			WidgetDefinition def = rules.definition(p.widget())
				.orElseThrow(() -> ApiException.badRequest("validation", "Unknown widget: " + p.widget()));
			DashboardWidget widget = p.id() == null ? null : existing.get(p.id());
			if (widget != null && (!widget.getWidgetCode().equals(def.code()) || !seen.add(p.id()))) {
				widget = null;
			}
			if (widget == null) {
				// Solo los widgets nuevos tienen que estar disponibles; los ya guardados se conservan
				rules.requireUsable(userId, def.code(), hobby);
				widget = new DashboardWidget(dashboard, def.code());
			}
			if (p.w() < def.minW() || p.w() > GridLayout.COLUMNS || p.h() < def.minH() || p.h() > GridLayout.MAX_HEIGHT) {
				throw ApiException.badRequest("validation", "Widget %s: w %d-%d, h %d-%d".formatted(def.code(),
						def.minW(), GridLayout.COLUMNS, def.minH(), GridLayout.MAX_HEIGHT));
			}
			next.add(widget);
			sizes.add(new GridLayout.Size(p.w(), p.h()));
			configs.add(WidgetRules.cleanConfig(def, p.config()));
		}
		List<GridLayout.Cell> cells = GridLayout.place(sizes, next.stream().map(w -> WidgetScopes.SECTION.equals(w.getWidgetCode())).toList());
		for (int i = 0; i < next.size(); i++) {
			next.get(i).place(i, cells.get(i), configs.get(i));
		}
		dashboard.getWidgets().removeIf(w -> !next.contains(w));
		next.stream().filter(w -> !dashboard.getWidgets().contains(w)).forEach(dashboard.getWidgets()::add);
		dashboard.getWidgets().sort(java.util.Comparator.comparingInt(next::indexOf));
	}

	private Dashboard own(UUID userId, UUID id) {
		return dashboards.findLive(id)
			.filter(d -> d.getUserId().equals(userId))
			.orElseThrow(() -> ApiException.notFound("Dashboard"));
	}

	private Dashboard visible(UUID id, Optional<UUID> viewer) {
		Dashboard dashboard = dashboards.findLive(id).orElseThrow(() -> ApiException.notFound("Dashboard"));
		if (dashboard.getUserId().equals(viewer.orElse(null))) {
			return dashboard;
		}
		PublicUser owner = users.byId(dashboard.getUserId()).orElseThrow(() -> ApiException.notFound("Dashboard"));
		if (dashboard.getVisibility() != Dashboard.Visibility.PUBLIC || !users.canSee(owner, viewer.orElse(null), true)) {
			throw ApiException.notFound("Dashboard");
		}
		return dashboard;
	}

	private PublicUser owner(UUID userId) {
		return users.byId(userId).orElseThrow(() -> ApiException.notFound("User"));
	}

	private HobbySummary hobby(String slug) {
		if (slug == null || slug.isBlank()) {
			return null;
		}
		return hobbies.activeHobby(slug).orElseThrow(() -> ApiException.notFound("Hobby"));
	}

	private Optional<HobbySummary> activeHobby(UUID id) {
		return hobbies.activeHobbies().stream().filter(h -> h.id().equals(id)).findFirst();
	}

	private DashboardSummaryView summary(Dashboard d) {
		WidgetScopes.Scope scope = scopes.of(d);
		Optional<HobbySummary> hobby = Optional.ofNullable(scope.hobby());
		return new DashboardSummaryView(d.getId(), d.getName(), hobby.map(HobbySummary::slug).orElse(null),
				hobby.map(h -> I18n.resolve(h.name())).orElse(null), scope.partCode(), partName(scope), d.getVisibility().name(), d.isDefault(),
				d.getWidgets().size(), d.getUpdatedAt());
	}

	private static String partName(WidgetScopes.Scope scope) {
		return scope.part() == null ? null : I18n.resolve(scope.part().label());
	}

	private DashboardWidgetView widget(DashboardWidget w, WidgetScopes.Scope scope) {
		Optional<HobbySummary> hobby = Optional.ofNullable(scope.hobby());
		return new DashboardWidgetView(w.getId(), w.getWidgetCode(), widgetName(w.getWidgetCode()), w.getX(), w.getY(),
				w.getW(), w.getH(), w.getConfig(), hobby.map(HobbySummary::slug).orElse(null),
				hobby.map(h -> I18n.resolve(h.name())).orElse(null), hobby.map(HobbySummary::color).orElse(null),
				scope.partCode(), partName(scope));
	}

	private DashboardView view(Dashboard d, PublicUser owner, boolean mine) {
		return view(d, owner, mine ? owner.id() : null);
	}

	/** @param viewer quien lo mira (null = sin sesión) */
	private DashboardView view(Dashboard d, PublicUser owner, UUID viewer) {
		WidgetScopes.Scope scope = scopes.of(d);
		Optional<HobbySummary> hobby = Optional.ofNullable(scope.hobby());
		Optional<Theme> theme = d.getThemeCode() == null ? Optional.empty()
				: catalog.theme(d.getThemeCode()).filter(Theme::active);
		String accent = theme.map(DashboardService::accent).orElse(null);
		Map<String, Object> tokens = theme.map(t -> (Map<String, Object>) new java.util.HashMap<>(t.tokens()))
			.orElseGet(java.util.HashMap::new);
		tokens.remove("accent");
		List<WidgetScopes.Scope> each = scopes.of(d, d.getWidgets());
		List<DashboardWidgetView> widgets = new ArrayList<>();
		for (int i = 0; i < each.size(); i++) {
			widgets.add(widget(d.getWidgets().get(i), each.get(i)));
		}
		return new DashboardView(d.getId(), d.getName(), hobby.map(HobbySummary::slug).orElse(null),
				hobby.map(h -> I18n.resolve(h.name())).orElse(null), hobby.map(HobbySummary::color).orElse(null),
				scope.partCode(), partName(scope), d.getVisibility().name(), d.isDefault(), d.getThemeCode() == null ? "DEFAULT" : d.getThemeCode(), accent,
				tokens, owner.id().equals(viewer), owner.username(), owner.displayName(), d.getVersion(), widgets,
				d.getUpdatedAt(), ratings.of(List.of(d.getId()), viewer).getOrDefault(d.getId(), DashboardRatings.NONE),
				viewer == null || owner.id().equals(viewer) ? null : copies(viewer, List.of(d.getId())).get(d.getId()));
	}

	/** Panel de otra persona → mi copia. */
	private Map<UUID, UUID> copies(UUID userId, List<UUID> sources) {
		Map<UUID, UUID> out = new HashMap<>();
		if (!sources.isEmpty()) {
			dashboards.findCopies(userId, sources).forEach(c -> out.put(c.getCopiedFrom(), c.getId()));
		}
		return out;
	}

	private static String accent(Theme theme) {
		return theme.tokens().get("accent") instanceof String s ? s : null;
	}

}
