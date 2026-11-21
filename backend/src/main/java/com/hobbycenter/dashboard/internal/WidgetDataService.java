package com.hobbycenter.dashboard.internal;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.community.CommunityCatalog;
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
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetCommunityView;
import com.hobbycenter.dashboard.internal.DashboardDtos.WidgetItemView;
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

	/** Widgets que muestran la colección (o el seguimiento, que va con ella). */
	private static final Set<String> COLLECTION_WIDGETS = Set.of("COLLECTION_SUMMARY", "NOW_PLAYING",
			"RECENTLY_ADDED", "TRACKING_STATS");

	private final CollectionInsights insights;

	private final WidgetRules rules;

	private final ActivityCatalog activity;

	private final CommunityCatalog communities;

	WidgetDataService(CollectionInsights insights, WidgetRules rules, ActivityCatalog activity,
			CommunityCatalog communities) {
		this.communities = communities;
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
		var hobbyId = hobby == null ? null : hobby.id();
		int limit = config.get("limit") instanceof Number n ? n.intValue() : 6;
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
				String label = insights.trackingStates(hobbyId)
					.stream()
					.filter(s -> s.code().equals(status))
					.findFirst()
					.map(s -> I18n.resolve(s.label()))
					.orElse(null);
				yield items(code, insights.entries(owner.id(), hobbyId, Kind.TRACKING, status, limit, publicView), label);
			}
			case "WISHLIST_TOP" ->
				items(code, insights.entries(owner.id(), hobbyId, Kind.WISHLIST, null, limit, publicView), null);
			case "RECENTLY_ADDED" -> items(code,
					insights.entries(owner.id(), hobbyId, Kind.RECENT_COLLECTION, null, limit, publicView), null);
			case "TRACKING_STATS" -> {
				List<StatusCount> counts = insights.statusCounts(owner.id(), hobbyId, publicView);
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
			case "MY_ACTIVITY" -> new WidgetDataView(code, WidgetState.OK, null, null, null, null, null, null,
					activity.recent(owner.id(), viewer, limit)
						.stream()
						.map(a -> new WidgetActivityView(a.id(), a.verb(), a.objectTitle(), a.statusLabel(), a.itemId(),
								a.hobby(), a.coverUrl(), a.createdAt()))
						.toList(), null);
			// Comunidades del dueño; en vista pública, solo las públicas
			case "MY_COMMUNITIES" -> new WidgetDataView(code, WidgetState.OK, null, null, null, null, null, null, null,
					communities.memberships(owner.id(), !publicView, limit)
						.stream()
						.map(c -> new WidgetCommunityView(c.slug(), c.name(), c.visibility(), c.memberCount(), c.role(),
								c.avatarUrl(), c.lastPostAt()))
						.toList());
			// Definición nueva sin código que la pinte todavía
			default -> WidgetDataView.empty(code, WidgetState.UNAVAILABLE);
		};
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
