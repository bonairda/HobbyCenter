package com.hobbycenter.engagement.internal;

import java.util.Set;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.collection.CollectionEvents.ActivityLogged;
import com.hobbycenter.collection.CollectionEvents.ItemAddedToCollection;
import com.hobbycenter.collection.CollectionEvents.ItemAddedToWishlist;
import com.hobbycenter.collection.CollectionEvents.TrackingStatusChanged;
import com.hobbycenter.community.CommunityEvents.PostReplied;
import com.hobbycenter.community.CommunityEvents.TopicCreated;
import com.hobbycenter.engagement.EngagementEvents.ReviewPublished;
import com.hobbycenter.engagement.internal.EngagementDtos.Metric;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;

/**
 * Evalúa los logros cuando llega un evento que puede cambiar una métrica (después del
 * commit, con entrega fiable de Modulith) y borra los datos al anonimizar una cuenta.
 */
@Component
class EngagementListeners {

	private final AchievementService achievements;

	private final ReviewService reviews;

	private final GoalService goals;

	EngagementListeners(AchievementService achievements, ReviewService reviews, GoalService goals) {
		this.achievements = achievements;
		this.reviews = reviews;
		this.goals = goals;
	}

	@ApplicationModuleListener
	void on(ItemAddedToCollection e) {
		achievements.evaluate(e.userId(), Set.of(Metric.COLLECTION_SIZE));
		goals.evaluate(e.userId());
	}

	/** Una entrada del diario cuenta para los retos de sesiones (ADR-102). */
	@ApplicationModuleListener
	void on(ActivityLogged e) {
		goals.evaluate(e.userId());
	}

	@ApplicationModuleListener
	void on(ItemAddedToWishlist e) {
		achievements.evaluate(e.userId(), Set.of(Metric.WISHLIST_SIZE));
	}

	@ApplicationModuleListener
	void on(TrackingStatusChanged e) {
		achievements.evaluate(e.userId(), Set.of(Metric.COMPLETED));
		goals.evaluate(e.userId());
	}

	@ApplicationModuleListener
	void on(ReviewPublished e) {
		if (e.created()) {
			achievements.evaluate(e.userId(), Set.of(Metric.REVIEWS));
		}
	}

	@ApplicationModuleListener
	void on(TopicCreated e) {
		achievements.evaluate(e.authorId(), Set.of(Metric.COMMUNITY_POSTS));
	}

	@ApplicationModuleListener
	void on(PostReplied e) {
		achievements.evaluate(e.authorId(), Set.of(Metric.COMMUNITY_POSTS));
	}

	@ApplicationModuleListener
	void on(UserAnonymized e) {
		reviews.deleteAllOf(e.userId());
		achievements.deleteAllOf(e.userId());
		goals.deleteAllOf(e.userId());
	}

}
