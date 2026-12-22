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

	WidgetDataService(CollectionInsights insights, WidgetRules rules, ActivityCatalog activity,
			CommunityCatalog communities, NewsCatalog news, HobbyCatalog hobbies, EngagementCatalog engagement) {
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
	 * @param hobby ámbito del dashboard; null = todos los hobbies
	 */
	WidgetDataView data(WidgetDefinition def, Map<String, Object> config, PublicUser owner, UUID viewer,
			boolean publicView, HobbySummary hobby) {
		String code = def.code();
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
				Summary s = insights.summary(owner.id(), hobbyId, publicView);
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
					yield items(code, insights.entries(owner.id(), null, Kind.TRACKING, null, limit, publicView),
							I18n.resolve(TrackingStates.label(TrackingStates.IN_PROGRESS, Map.of())));
				}
				// El widget se llama como su estado y solo enseña lo que está en él (ADR-172)
				StatusCount state = insights.trackingState(owner.id(), hobbyId, status).orElse(null);
				yield state == null ? items(code, List.of(), null)
						: items(code, insights.entries(owner.id(), hobbyId, Kind.TRACKING, state.code(), limit, publicView),
								I18n.resolve(state.label()));
			}
			case "WISHLIST_TOP" ->
				items(code, insights.entries(owner.id(), hobbyId, Kind.WISHLIST, null, limit, publicView), null);
			case "RECENTLY_ADDED" -> items(code,
					insights.entries(owner.id(), hobbyId, Kind.RECENT_COLLECTION, null, limit, publicView), null);
			case "TRACKING_STATS" -> {
				List<StatusCount> counts = insights.namedCounts(owner.id(), hobbyId, publicView);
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
			// Actividad del dueño con la privacidad del feed para quien mira (todos los hobbies)
			case "MY_ACTIVITY" -> new WidgetDataView(code, WidgetState.OK,
					activity.recent(owner.id(), viewer, limit)
						.stream()
						.map(a -> new WidgetActivityView(a.id(), a.verb(), a.objectTitle(), a.statusLabel(), a.itemId(),
								a.hobby(), a.coverUrl(), a.createdAt()))
						.toList(), null, null);
			// Comunidades del dueño (en el panel de un hobby, las suyas); en vista pública, solo las públicas
			case "MY_COMMUNITIES" -> new WidgetDataView(code, WidgetState.OK, null,
					communities.memberships(owner.id(), hobbyId, !publicView, limit)
						.stream()
						.map(c -> new WidgetCommunityView(c.slug(), c.name(), c.visibility(), c.memberCount(), c.role(),
								c.avatarUrl(), c.lastPostAt()))
						.toList(), null);
			// Noticias del hobby del dashboard o, en el global, de los hobbies que sigue el dueño
			case "NEWS" -> new WidgetDataView(code, WidgetState.OK, null, null, news(owner.id(), hobby, limit));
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
						.map(g -> new WidgetGoalView(g.metric(), g.hobby(),
								g.hobbyName() == null ? null : I18n.resolve(g.hobbyName()), g.target(), g.progress(),
								g.reachedAt()))
						.toList());
			// Gasto y valor por semanas, meses o años (ADR-194)
			case "SPENDING", "COLLECTION_VALUE" -> {
				var m = insights.money(owner.id(), hobbyId, config.get("period") instanceof String p ? p : "MONTH");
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

	private List<WidgetNewsView> news(UUID ownerId, HobbySummary hobby, int limit) {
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
		return news.latest(scope, limit)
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
