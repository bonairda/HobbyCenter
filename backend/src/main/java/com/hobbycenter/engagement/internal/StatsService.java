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
import com.hobbycenter.engagement.internal.EngagementDtos.UserCollectionStatsView;
import com.hobbycenter.engagement.internal.EngagementDtos.CountView;
import com.hobbycenter.engagement.internal.EngagementDtos.HobbyStatsView;
import com.hobbycenter.engagement.internal.EngagementDtos.UserStatsView;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.i18n.I18n;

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

	private final CollectionInsights collection;

	private final HobbyCatalog hobbies;

	private final ReviewService reviews;

	private final AchievementService achievements;

	private final Clock clock;

	StatsService(CollectionInsights collection, HobbyCatalog hobbies, ReviewService reviews,
			AchievementService achievements, Clock clock) {
		this.collection = collection;
		this.hobbies = hobbies;
		this.reviews = reviews;
		this.achievements = achievements;
		this.clock = clock;
	}

	UserStatsView of(PublicUser owner, boolean self) {
		UserCollectionStatsView collectionView = self || owner.showCollection() ? collection(owner.id(), !self) : null;
		int[] totals = achievements.totals(owner.id());
		return new UserStatsView(owner.username(), owner.displayName(), self, collectionView,
				reviews.summary("user_id", owner.id(), List.of()), totals[0], totals[1]);
	}

	private UserCollectionStatsView collection(UUID userId, boolean publicView) {
		Stats s = collection.stats(userId, publicView, LocalDate.now(clock.withZone(ZoneOffset.UTC)));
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
			collectionTotal += h.collectionCount();
			wishlist += h.wishlistCount();
			tracked += h.trackedCount();
			completed += h.completedCount();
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
