package com.hobbycenter.engagement.internal;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.engagement.EngagementCatalog;
import com.hobbycenter.shared.text.Stars;

@Service
@Transactional
class EngagementCatalogService implements EngagementCatalog {

	private final ReviewService reviews;

	private final AchievementService achievements;

	private final ItemCatalog items;

	private final GoalService goals;

	EngagementCatalogService(ReviewService reviews, AchievementService achievements, ItemCatalog items,
			GoalService goals) {
		this.goals = goals;
		this.reviews = reviews;
		this.achievements = achievements;
		this.items = items;
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<ReviewRef> review(UUID reviewId) {
		return reviews.byId(reviewId).map(r -> {
			String text = r.title() != null ? r.title() : r.body() != null ? r.body() : Stars.of(r.rating());
			String excerpt = text.length() > 120 ? text.substring(0, 119) + "…" : text;
			String hobby = items.find(r.itemId()).map(i -> reviews.slugs().get(i.hobbyId())).orElse(null);
			String path = hobby == null ? null : "/h/" + hobby + "/items/" + r.itemId() + "#review-" + r.id();
			return new ReviewRef(r.id(), r.itemId(), r.userId(), excerpt, path);
		});
	}

	@Override
	public boolean removeReview(UUID reviewId) {
		return reviews.remove(reviewId);
	}

	@Override
	@Transactional(readOnly = true)
	public List<UnlockedAchievement> recentAchievements(UUID userId, int limit) {
		return achievements.recent(userId, limit);
	}

	@Override
	public List<GoalSummary> currentGoals(UUID userId) {
		return goals.list(userId, goals.currentYear())
			.stream()
			.map(p -> new GoalSummary(p.goal().metric().name(), p.label(), p.hobby(), p.hobbyName(), p.goal().target(),
					p.progress(), p.goal().reachedAt()))
			.toList();
	}

}
