package com.hobbycenter.engagement.internal;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.CollectionInsights.HobbyStats;
import com.hobbycenter.collection.CollectionInsights.Stats;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.engagement.internal.EngagementDtos.AdvancedStatsView;
import com.hobbycenter.engagement.internal.EngagementDtos.HobbyValueView;
import com.hobbycenter.engagement.internal.EngagementDtos.MoneyAmountView;
import com.hobbycenter.engagement.internal.EngagementDtos.MonthSpendView;
import com.hobbycenter.engagement.internal.EngagementDtos.UserCollectionStatsView;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.engagement.internal.EngagementDtos.CountView;
import com.hobbycenter.engagement.internal.EngagementDtos.HobbyStatsView;
import com.hobbycenter.engagement.internal.EngagementDtos.UserStatsView;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;

/**
 * Estadísticas personales: proyección de lectura sobre la colección (sin tablas propias)
 * más reseñas y logros. A otros usuarios solo se les muestra la colección si el dueño la
 * hace visible y nunca los items privados; el desglose por hobby solo incluye hobbies
 * con el módulo STATISTICS (ADR-049).
 */
@Service
@Transactional(readOnly = true)
class StatsService {

	static final String MODULE = "STATISTICS";

	/** Feature de las estadísticas avanzadas (Premium). */
	static final String ADVANCED = "stats.advanced";

	private final CollectionInsights collection;

	private final HobbyCatalog hobbies;

	private final ReviewService reviews;

	private final AchievementService achievements;

	private final Clock clock;

	private final EntitlementService entitlements;

	StatsService(CollectionInsights collection, HobbyCatalog hobbies, ReviewService reviews,
			AchievementService achievements, Clock clock, EntitlementService entitlements) {
		this.entitlements = entitlements;
		this.collection = collection;
		this.hobbies = hobbies;
		this.reviews = reviews;
		this.achievements = achievements;
		this.clock = clock;
	}

	/** @param hobby slug; todo menos la lista de hobbies y los logros, solo de ese (ADR-297) */
	UserStatsView of(PublicUser owner, String hobby, boolean self) {
		UUID hobbyId = hobbyId(hobby);
		boolean showCollection = self || owner.showCollection();
		Stats s = showCollection ? collection.stats(owner.id(), hobbyId, !self, LocalDate.now(clock.withZone(ZoneOffset.UTC))) : null;
		UserCollectionStatsView collectionView = s == null ? null : collection(owner.id(), hobbyId, s);
		int[] totals = achievements.totals(owner.id());
		boolean advancedAllowed = self && entitlements.has(owner.id(), ADVANCED);
		return new UserStatsView(owner.username(), owner.displayName(), self, collectionView,
				hobbyId == null ? reviews.summary("user_id", owner.id(), List.of()) : reviews.summary(owner.id(), hobbyId), totals[0], totals[1],
				advancedAllowed && s != null ? advanced(s) : null, self && !advancedAllowed);
	}

	UUID hobbyId(String slug) {
		return slug == null || slug.isBlank() ? null
				: hobbies.activeHobby(slug).map(HobbySummary::id).orElseThrow(() -> ApiException.notFound("Hobby"));
	}

	/** Gasto y valor de la colección (Premium). */
	private AdvancedStatsView advanced(Stats s) {
		Map<UUID, HobbySummary> active = hobbies.activeHobbies()
			.stream()
			.collect(Collectors.toMap(HobbySummary::id, h -> h));
		Map<String, Long> total = new java.util.TreeMap<>();
		List<HobbyValueView> byHobby = new ArrayList<>();
		s.valueByHobby().forEach((hobbyId, amounts) -> {
			amounts.forEach((c, v) -> total.merge(c, v, Long::sum));
			HobbySummary h = active.get(hobbyId);
			if (h != null) {
				byHobby.add(new HobbyValueView(h.slug(), I18n.resolve(h.name()), amounts(amounts)));
			}
		});
		List<MonthSpendView> months = s.spentPerMonth()
			.entrySet()
			.stream()
			.map(e -> new MonthSpendView(e.getKey(), amounts(e.getValue())))
			.toList();
		return new AdvancedStatsView(amounts(total), byHobby, months);
	}

	private static List<MoneyAmountView> amounts(Map<String, Long> byCurrency) {
		return byCurrency.entrySet().stream().map(e -> new MoneyAmountView(e.getKey(), e.getValue())).toList();
	}

	private UserCollectionStatsView collection(UUID userId, UUID hobbyId, Stats s) {
		Set<UUID> enabled = hobbies.activeHobbies()
			.stream()
			.filter(h -> h.moduleEnabled(MODULE))
			.map(HobbySummary::id)
			.collect(Collectors.toSet());
		Map<UUID, Long> reviewCounts = reviews.countsByHobby(userId);
		long collectionTotal = 0;
		long wishlist = 0;
		long tracked = 0;
		long completed = 0;
		List<HobbyStatsView> perHobby = new ArrayList<>();
		for (HobbyStats h : s.hobbies()) {
			if (hobbyId == null || hobbyId.equals(h.hobbyId())) {
				collectionTotal += h.collectionCount();
				wishlist += h.wishlistCount();
				tracked += h.trackedCount();
				completed += h.completedCount();
			}
			if (enabled.contains(h.hobbyId())) {
				perHobby.add(new HobbyStatsView(h.slug(), I18n.resolve(h.name()), h.icon(), h.color(), h.collectionCount(),
						h.wishlistCount(), h.trackedCount(), h.completedCount(), reviewCounts.getOrDefault(h.hobbyId(), 0L)));
			}
		}
		List<CountView> months = s.addedPerMonth().entrySet().stream().map(e -> new CountView(e.getKey(), e.getValue())).toList();
		List<CountView> years = s.completedPerYear()
			.entrySet()
			.stream()
			.map(e -> new CountView(String.valueOf(e.getKey()), e.getValue()))
			.toList();
		List<Long> ratings = new ArrayList<>();
		for (int i = 1; i <= 10; i++) {
			ratings.add(s.ratings().getOrDefault(i, 0L));
		}
		return new UserCollectionStatsView(collectionTotal, wishlist, tracked, completed, perHobby, months, years, ratings);
	}

}
