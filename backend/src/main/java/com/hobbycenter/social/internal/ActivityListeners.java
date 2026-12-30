package com.hobbycenter.social.internal;

import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.collection.CollectionEvents.ActivityLogged;
import com.hobbycenter.collection.CollectionEvents.ItemAddedToCollection;
import com.hobbycenter.collection.CollectionEvents.ItemAddedToWishlist;
import com.hobbycenter.collection.CollectionEvents.ListCreated;
import com.hobbycenter.collection.CollectionEvents.TrackingStatusChanged;
import com.hobbycenter.collection.TrackingStates;
import com.hobbycenter.community.CommunityEvents.TopicCreated;
import com.hobbycenter.engagement.EngagementEvents.ReviewPublished;
import com.hobbycenter.engagement.EngagementEvents.ReviewRemoved;
import com.hobbycenter.identity.events.IdentityEvents.UserBlocked;
import com.hobbycenter.identity.events.IdentityEvents.UserFollowed;
import com.hobbycenter.shared.text.Stars;
import com.hobbycenter.social.internal.ActivityStore.Verb;

/**
 * Genera la actividad a partir de eventos de otros módulos (después del commit, con
 * entrega fiable de Modulith). Una misma acción repetida en poco tiempo (añadir y
 * quitar, ir y volver de un estado) no se duplica en el feed.
 */
@Component
class ActivityListeners {

	private static final Duration DEDUP_WINDOW = Duration.ofHours(12);

	/** Lo mismo en el mismo hobby dentro de este rato es una sola novedad. */
	private static final Duration GROUP_WINDOW = Duration.ofHours(1);

	private final ActivityStore store;

	private final Clock clock;

	ActivityListeners(ActivityStore store, Clock clock) {
		this.store = store;
		this.clock = clock;
	}

	@ApplicationModuleListener
	void on(ItemAddedToCollection e) {
		item(e.userId(), Verb.ADDED_TO_COLLECTION, e.itemId(), e.hobbyId(), Map.of(), null, !e.privateEntry());
	}

	@ApplicationModuleListener
	void on(ItemAddedToWishlist e) {
		item(e.userId(), Verb.ADDED_TO_WISHLIST, e.itemId(), e.hobbyId(), Map.of(), null, !e.privateEntry());
	}

	@ApplicationModuleListener
	void on(TrackingStatusChanged e) {
		// Dejar para luego algo que ya se seguía no es una novedad (también lo hace Steam solo, ADR-382)
		if (e.newStatus() == null || e.oldStatus() != null && TrackingStates.same(TrackingStates.PLANNED, e.newStatus())) {
			return;
		}
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("status", e.newStatus());
		payload.put("statusLabel", e.newStatusLabel());
		item(e.userId(), Verb.TRACKING_CHANGED, e.itemId(), e.hobbyId(), payload, e.newStatus(), !e.privateEntry());
	}

	/** Entrada pública del diario: «anotó una partida de…» (ADR-102); las privadas no salen. */
	@ApplicationModuleListener
	void on(ActivityLogged e) {
		if (!e.publicEntry()) {
			return;
		}
		Map<String, String> label = switch (e.kind()) {
			case "PLAY" -> Map.of("es", "una partida", "en", "a game");
			case "READ" -> Map.of("es", "una lectura", "en", "a reading");
			case "WATCH" -> Map.of("es", "un visionado", "en", "a viewing");
			default -> Map.of("es", "una sesión", "en", "a session");
		};
		store.insert(e.userId(), Verb.LOGGED, "ITEM", e.itemId(), e.hobbyId(),
				Map.of("statusLabel", label, "kind", e.kind(), "day", e.day().toString()), true, clock.instant());
	}

	@ApplicationModuleListener
	void on(ListCreated e) {
		if (e.publicList()) {
			store.insert(e.userId(), Verb.CREATED_LIST, "LIST", e.listId(), null, Map.of("name", e.name()), true,
					clock.instant());
		}
	}

	/** Topic nuevo en una comunidad pública (los de comunidades privadas no salen en la actividad). */
	@ApplicationModuleListener
	void on(TopicCreated e) {
		if (e.publicCommunity()) {
			store.insert(e.authorId(), Verb.POSTED_TOPIC, "TOPIC", e.topicId(), null,
					Map.of("title", e.title(), "communitySlug", e.communitySlug()), true, clock.instant());
		}
	}

	/** Solo la reseña nueva (no sus ediciones); la nota va como etiqueta. */
	@ApplicationModuleListener
	void on(ReviewPublished e) {
		if (e.created()) {
			String stars = Stars.of(e.rating());
			store.insert(e.userId(), Verb.REVIEWED, "ITEM", e.itemId(), e.hobbyId(),
					Map.of("statusLabel", Map.of("es", stars, "en", stars), "rating", e.rating()), true, clock.instant());
		}
	}

	@ApplicationModuleListener
	void on(ReviewRemoved e) {
		store.deleteReview(e.userId(), e.itemId(), clock.instant());
	}

	@ApplicationModuleListener
	void on(UserFollowed e) {
		if (!store.recentDuplicate(e.followerId(), Verb.FOLLOWED, e.followeeId(), null,
				clock.instant().minus(DEDUP_WINDOW))) {
			store.insert(e.followerId(), Verb.FOLLOWED, "USER", e.followeeId(), null, Map.of(), true, clock.instant());
		}
	}

	@ApplicationModuleListener
	void on(UserBlocked e) {
		store.deleteFollow(e.blockerId(), e.blockedId(), clock.instant());
		store.deleteFollow(e.blockedId(), e.blockerId(), clock.instant());
	}

	private void item(java.util.UUID actor, Verb verb, java.util.UUID itemId, java.util.UUID hobbyId,
			Map<String, Object> payload, String status, boolean publicActivity) {
		if (store.recentDuplicate(actor, verb, itemId, status, clock.instant().minus(DEDUP_WINDOW))) {
			return;
		}
		store.insertGrouped(actor, verb, itemId, hobbyId, payload, status, publicActivity, clock.instant(), GROUP_WINDOW);
	}

}
