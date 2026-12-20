package com.hobbycenter.social.internal;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.social.ActivityCatalog;
import com.hobbycenter.social.internal.SocialDtos.ActivityView;

/** Implementación de {@link ActivityCatalog} sobre {@link ActivityService}. */
@Service
@Transactional(readOnly = true)
class ActivityCatalogService implements ActivityCatalog {

	private final ActivityService service;

	private final ActivityStore store;

	ActivityCatalogService(ActivityService service, ActivityStore store) {
		this.service = service;
		this.store = store;
	}

	@Override
	public Optional<ActivityRef> activity(UUID activityId, UUID viewer) {
		return service.find(activityId, viewer)
			.map(v -> new ActivityRef(v.view().id(), v.actorId(), label(v.view()),
					store.hobby(activityId).orElse(null)));
	}

	@Override
	public Optional<CommentRef> comment(UUID commentId, UUID viewer) {
		return store.comment(commentId).filter(c -> activity(c.activityId(), viewer).isPresent()).map(c -> {
			String body = c.body();
			return new CommentRef(c.id(), c.activityId(), c.authorId(),
					body.length() > 120 ? body.substring(0, 117) + "…" : body);
		});
	}

	@Override
	@Transactional
	public void removeActivity(UUID activityId) {
		store.delete(activityId, Instant.now());
	}

	@Override
	@Transactional
	public void removeComment(UUID commentId) {
		store.deleteComment(commentId, Instant.now());
	}

	@Override
	public List<ActivityEntry> recent(UUID actorId, UUID viewer, int limit) {
		return service.recent(actorId, viewer, Math.clamp(limit, 1, 20))
			.stream()
			.map(a -> new ActivityEntry(a.id(), a.verb(), title(a), a.statusLabel(),
					a.item() == null ? null : a.item().id(), a.item() == null ? null : a.item().hobby(),
					a.item() == null ? null : a.item().coverUrl(), a.createdAt()))
			.toList();
	}

	private static String title(ActivityView a) {
		if (a.item() != null) {
			return a.item().title();
		}
		if (a.list() != null) {
			return a.list().name();
		}
		if (a.topic() != null) {
			return a.topic().title();
		}
		if (a.user() != null) {
			return a.user().displayName() != null ? a.user().displayName() : a.user().username();
		}
		return null;
	}

	private static String label(ActivityView a) {
		String title = title(a);
		return a.actor().username() + (title == null ? "" : " · " + title);
	}

}
