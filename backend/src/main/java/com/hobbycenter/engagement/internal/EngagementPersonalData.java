package com.hobbycenter.engagement.internal;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.identity.PersonalDataContributor;

/** Exportación RGPD: reseñas y logros (el borrado está en {@link EngagementListeners}). */
@Component
class EngagementPersonalData implements PersonalDataContributor {

	private final ReviewService reviews;

	private final AchievementService achievements;

	private final GoalService goals;

	private final PartRatingService partRatings;

	EngagementPersonalData(ReviewService reviews, AchievementService achievements, GoalService goals,
			PartRatingService partRatings) {
		this.partRatings = partRatings;
		this.goals = goals;
		this.reviews = reviews;
		this.achievements = achievements;
	}

	@Override
	public String section() {
		return "engagement";
	}

	@Override
	public Object export(UUID userId) {
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("reviews", reviews.allOf(userId).stream().map(r -> {
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("itemId", r.itemId().toString());
			m.put("rating", r.rating());
			m.put("title", r.title());
			m.put("body", r.body());
			m.put("containsSpoilers", r.spoilers());
			m.put("createdAt", r.createdAt().toString());
			return m;
		}).toList());
		data.put("reviewReplies", reviews.repliesOf(userId));
		data.put("helpfulVotes", reviews.votesOf(userId));
		data.put("episodeRatings", partRatings.export(userId));
		data.put("achievements", achievements.export(userId));
		data.put("goals", goals.export(userId));
		return data;
	}

}
