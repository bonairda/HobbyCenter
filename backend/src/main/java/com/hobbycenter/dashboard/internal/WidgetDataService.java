package com.hobbycenter.dashboard.internal;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.TrackingStates;
import com.hobbycenter.community.CommunityCatalog;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.news.NewsCatalog;
import com.hobbycenter.engagement.EngagementCatalog;
import com.hobbycenter.social.ActivityCatalog;
import com.hobbycenter.collection.CollectionInsights.Entry;
import com.hobbycenter.collection.CollectionInsights.Kind;
import com.hobbycenter.collection.CollectionInsights.StatusCount;
import com.hobbycenter.collection.CollectionInsights.Summary;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.configuration.WidgetCatalog.WidgetDefinition;
import com.hobbycenter.dashboard.internal.DashboardDtos.HobbyChipView;
import com.hobbycenter.dashboard.internal.DashboardDtos.MoneyView;
import com.hobbycenter.dashboard.internal.DashboardDtos.StatusCountView;
import com.hobbycenter.dashboard.internal.DashboardDtos.SummaryData;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetDataView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetActivityView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetAchievementView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetCommunityView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetItemView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetGoalView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetMoneyPointView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetMoneyView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetNewsView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetState;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.i18n.I18n;

/**
 * Datos de cada tipo de widget a partir de la colección del dueño del dashboard. En
 * vista pública aplica la privacidad del dueño (ADR-038): las secciones que no muestra
 * devuelven {@link WidgetState#PRIVATE} y nunca salen importes ni items privados.
 */
@Service
class WidgetDataService {

	/** «Sin límite» (0, ADR-196): un tope para que un panel no pida la colección entera. */
	private static final int UNLIMITED = 1000;

	/** Widgets que muestran la colección (o el seguimiento, que va con ella). */
	private static final Set<String> COLLECTION_WIDGETS = Set.of("COLLECTION_SUMMARY", "NOW_PLAYING",
			"RECENTLY_ADDED", "TRACKING_STATS");

	private static final Set<String> MONEY_WIDGETS = Set.of("SPENDING", "COLLECTION_VALUE");

	private final CollectionInsights insights;

	private final WidgetRules rules;

	private final ActivityCatalog activity;

	private final CommunityCatalog communities;

	private final NewsCatalog news;

	private final HobbyCatalog hobbies;

	private final EngagementCatalog engagement;

	private final ItemCatalog items;

	WidgetDataService(CollectionInsights insights, WidgetRules rules, ActivityCatalog activity,
			CommunityCatalog communities, NewsCatalog news, HobbyCatalog hobbies, EngagementCatalog engagement,
			ItemCatalog items) {
		this.items = items;
		this.engagement = engagement;
		this.communities = communities;
		this.news = news;
		this.hobbies = hobbies;
		this.insights = insights;
		this.rules = rules;
		this.activity = activity;
	}

	/**
	 * @param owner dueño del dashboard
	 * @param viewer quien mira (null = anónimo)
	 * @param publicView lo mira otra persona
	 * @param scope hobby y categoría que mira (ADR-245)
	 */
	WidgetDataView data(WidgetDefinition def, Map<String, Object> config, PublicUser owner, UUID viewer,
			boolean publicView, WidgetScopes.Scope scope) {
		String code = def.code();
		HobbySummary hobby = scope.hobby();
		String part = scope.partCode();
		if (scope.gone()) {
			return WidgetDataView.empty(code, WidgetState.UNAVAILABLE);
		}
		if (rules.check(owner.id(), def, hobby) != null) {
			return WidgetDataView.empty(code, WidgetState.UNAVAILABLE);
		}
		if (publicView && ((COLLECTION_WIDGETS.contains(code) && !owner.showCollection())
				|| (code.equals("WISHLIST_TOP") && !owner.showWishlist())
				|| (code.equals("MY_ACTIVITY") && !owner.showActivity()))) {
			return WidgetDataView.empty(code, WidgetState.PRIVATE);
		}
		// El dinero es solo de su dueño, aunque el panel sea público
		if (publicView && MONEY_WIDGETS.contains(code)) {
			return WidgetDataView.empty(code, WidgetState.PRIVATE);
		}
		var hobbyId = hobby == null ? null : hobby.id();
		int chosen = config.get("limit") instanceof Number n ? n.intValue() : 6;
		int limit = chosen <= 0 ? UNLIMITED : chosen;
		return switch (code) {
			case "COLLECTION_SUMMARY" -> {
				Summary s = insights.summary(owner.id(), hobbyId, part, publicView);
				boolean wishlistVisible = !publicView || owner.showWishlist();
				yield new WidgetDataView(code, WidgetState.OK,
						new SummaryData(s.collectionCount(), s.totalQuantity(), wishlistVisible ? s.wishlistCount() : null,
								s.trackedCount(), s.hobbyCount(),
								s.values().entrySet().stream().map(e -> new MoneyView(e.getKey(), e.getValue())).toList()),
						null, null, null, null, null);
			}
			case "NOW_PLAYING" -> {
				String status = config.get("status") instanceof String st && !st.isBlank() ? st : "IN_PROGRESS";
				if (hobbyId == null && TrackingStates.IN_PROGRESS.equals(status)) {
					// En un panel de todos los hobbies, sin elegir otro, todo lo que está en curso (ADR-180)
					yield items(code, insights.entries(owner.id(), null, null, Kind.TRACKING, null, limit, publicView),
							I18n.resolve(TrackingStates.label(TrackingStates.IN_PROGRESS, Map.of())));
				}
				// El widget se llama como su estado y solo enseña lo que está en él (ADR-172)
				StatusCount state = insights.trackingState(owner.id(), hobbyId, part, status).orElse(null);
				yield state == null ? items(code, List.of(), null)
						: items(code, insights.entries(owner.id(), hobbyId, part, Kind.TRACKING, state.code(), limit, publicView),
								I18n.resolve(state.label()));
			}
			case "WISHLIST_TOP" ->
				items(code, insights.entries(owner.id(), hobbyId, part, Kind.WISHLIST, null, limit, publicView), null);
			case "RECENTLY_ADDED" -> items(code,
					insights.entries(owner.id(), hobbyId, part, Kind.RECENT_COLLECTION, null, limit, publicView), null);
			case "TRACKING_STATS" -> {
				List<StatusCount> counts = insights.namedCounts(owner.id(), hobbyId, part, publicView);
				yield new WidgetDataView(code, WidgetState.OK, null, null, null,
						counts.stream().map(c -> new StatusCountView(c.code(), I18n.resolve(c.label()), c.count())).toList(),
						null, null);
			}
			case "MY_HOBBIES" -> new WidgetDataView(code, WidgetState.OK, null, null, null, null,
					insights.followedHobbies(owner.id())
						.stream()
						.map(h -> new HobbyChipView(h.slug(), I18n.resolve(h.name()), h.icon(), h.color()))
						.toList(),
					null);
			case "NOTE" -> new WidgetDataView(code, WidgetState.OK, null, null, null, null, null,
					config.get("text") instanceof String t ? t : "");
			// Actividad del dueño con la privacidad del feed para quien mira ; en el panel de un hobby, solo la suya
			case "MY_ACTIVITY" -> new WidgetDataView(code, WidgetState.OK,
					activity(owner.id(), viewer, scope, limit)
						.stream()
						.map(a -> new WidgetActivityView(a.id(), a.verb(), a.objectTitle(), a.statusLabel(), a.itemId(),
								a.hobby(), a.coverUrl(), a.createdAt()))
						.toList(), null, null);
			// Comunidades del dueño (en el panel de un hobby, las suyas); en vista pública, solo las públicas
			case "MY_COMMUNITIES" -> new WidgetDataView(code, WidgetState.OK, null,
					communities.memberships(owner.id(), hobbyId, scope.section(), !publicView, limit)
						.stream()
						.map(c -> new WidgetCommunityView(c.slug(), c.name(), c.visibility(), c.memberCount(), c.role(),
								c.avatarUrl(), c.lastPostAt()))
						.toList(), null);
			// Noticias del hobby del dashboard o, en el global, de los hobbies que sigue el dueño
			case "NEWS" -> new WidgetDataView(code, WidgetState.OK, null, null, news(owner.id(), hobby, scope.section(), limit));
			// Últimos logros del dueño (públicos como su perfil)
			case "ACHIEVEMENTS" -> new WidgetDataView(code, WidgetState.OK, null, null, null, null, null, null, null, null,
					null, engagement.recentAchievements(owner.id(), limit)
						.stream()
						.map(a -> new WidgetAchievementView(a.code(), I18n.resolve(a.name()), a.icon(), a.points(),
								a.unlockedAt()))
						.toList());
			// Retos del año del dueño (ADR-102), públicos como sus estadísticas
			case "GOALS" -> new WidgetDataView(code, WidgetState.OK, null, null, null, null, null, null, null, null,
					null, null, engagement.currentGoals(owner.id())
						.stream()
						// El panel de un hobby enseña sus retos, no los de todos
						.filter(g -> hobby == null || hobby.slug().equals(g.hobby()))
						.map(g -> new WidgetGoalView(g.metric(), g.label() == null ? null : I18n.resolve(g.label()), g.hobby(),
								g.hobbyName() == null ? null : I18n.resolve(g.hobbyName()), g.target(), g.progress(),
								g.reachedAt()))
						.toList());
			// Gasto y valor por semanas, meses o años (ADR-194)
			case "SPENDING", "COLLECTION_VALUE" -> {
				var m = insights.money(owner.id(), hobbyId, part, config.get("period") instanceof String p ? p : "MONTH");
				yield WidgetDataView.money(code,
						new WidgetMoneyView(m.currency(), m.period(), m.spentCents(), m.previousCents(), m.valueCents(),
								m.valueChangeCents(), m.paidCents(),
								m.points()
									.stream()
									.map(p -> new WidgetMoneyPointView(p.start(), p.spentCents(), p.valueCents()))
									.toList()));
			}
			// Definición nueva sin código que la pinte todavía
			default -> WidgetDataView.empty(code, WidgetState.UNAVAILABLE);
		};
	}

	/** Más de las que caben: las de otros hobbies se descartan después. */
	private static final int ACTIVITY_WINDOW = 50;

	private List<ActivityCatalog.ActivityEntry> activity(UUID ownerId, UUID viewer, WidgetScopes.Scope scope, int limit) {
		if (scope.hobby() == null) {
			return activity.recent(ownerId, viewer, limit);
		}
		List<ActivityCatalog.ActivityEntry> found = activity.recent(ownerId, viewer, ACTIVITY_WINDOW)
			.stream()
			.filter(a -> scope.hobby().slug().equals(a.hobby()))
			.toList();
		Set<UUID> in = scope.part() == null ? null
				: items.inPart(found.stream().map(ActivityCatalog.ActivityEntry::itemId).filter(java.util.Objects::nonNull).toList(),
						scope.hobby().id(), scope.partCode());
		return found.stream().filter(a -> in == null || in.contains(a.itemId())).limit(limit).toList();
	}

	private List<WidgetNewsView> news(UUID ownerId, HobbySummary hobby, String section, int limit) {
		Map<UUID, String> slugs = hobbies.activeHobbies()
			.stream()
			.collect(Collectors.toMap(HobbySummary::id, HobbySummary::slug));
		List<UUID> scope;
		if (hobby != null) {
			scope = List.of(hobby.id());
		}
		else {
			Set<String> followed = insights.followedHobbies(ownerId)
				.stream()
				.map(CollectionInsights.FollowedHobby::slug)
				.collect(Collectors.toSet());
			scope = slugs.entrySet().stream().filter(e -> followed.contains(e.getValue())).map(Map.Entry::getKey).toList();
		}
		return news.latest(scope, section, limit)
			.stream()
			.map(n -> new WidgetNewsView(n.id(), n.title(), n.url(), n.imageUrl(), n.source(), slugs.get(n.hobbyId()),
					n.publishedAt()))
			.toList();
	}

	private static WidgetDataView items(String code, List<Entry> entries, String statusLabel) {
		return new WidgetDataView(code, WidgetState.OK, null,
				entries.stream()
					.map(e -> new WidgetItemView(e.itemId(), e.title(), e.hobby(), e.contentType(), e.coverUrl(),
							e.wishlistPriority(), e.trackingStatus(), e.progressPercent(), e.since()))
					.toList(),
				statusLabel, null, null, null);
	}

}
