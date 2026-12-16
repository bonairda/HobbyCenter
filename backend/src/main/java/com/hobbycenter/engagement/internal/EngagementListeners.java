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

	private final EvaluationQueue queue;

	private final PartRatingService partRatings;

	EngagementListeners(AchievementService achievements, ReviewService reviews, GoalService goals,
			EvaluationQueue queue, PartRatingService partRatings) {
		this.partRatings = partRatings;
		this.achievements = achievements;
		this.reviews = reviews;
		this.goals = goals;
		this.queue = queue;
	}

	// Los cambios de la colección llegan en ráfagas (importar, editar en bloque): se agrupan (ADR-109)

	@ApplicationModuleListener
	void on(ItemAddedToCollection e) {
		queue.request(e.userId(), Set.of(Metric.COLLECTION_SIZE), true);
	}

	/** Un set completo cuenta para los logros de sets (ADR-116). */
	@ApplicationModuleListener
	void on(com.hobbycenter.collection.CollectionEvents.SetCompleted e) {
		if (e.official()) {
			queue.request(e.userId(), Set.of(Metric.SETS_COMPLETED), false);
		}
	}

	/** Una entrada del diario cuenta para los retos de sesiones (ADR-102). */
	@ApplicationModuleListener
	void on(ActivityLogged e) {
		queue.request(e.userId(), Set.of(), true);
	}

	@ApplicationModuleListener
	void on(ItemAddedToWishlist e) {
		queue.request(e.userId(), Set.of(Metric.WISHLIST_SIZE), false);
	}

	@ApplicationModuleListener
	void on(TrackingStatusChanged e) {
		queue.request(e.userId(), Set.of(Metric.COMPLETED), true);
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
		partRatings.deleteAllOf(e.userId());
		achievements.deleteAllOf(e.userId());
		goals.deleteAllOf(e.userId());
	}

}
