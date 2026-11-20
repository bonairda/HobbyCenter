package com.hobbycenter.notification.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Bandeja de notificaciones in-app y preferencias. Las notificaciones leídas se
 * borran a los 90 días.
 */
@RestController
@RequestMapping("/api/v1")
class NotificationController {

	private static final Duration RETENTION = Duration.ofDays(90);

	private final NotificationStore store;

	private final UserDirectory users;

	private final Clock clock;

	private final NotificationStream stream;

	NotificationController(NotificationStore store, UserDirectory users, Clock clock, NotificationStream stream) {
		this.stream = stream;
		this.store = store;
		this.users = users;
		this.clock = clock;
	}

	record ActorView(@Schema(requiredMode = REQUIRED) String username, String displayName, String avatarUrl) {
	}

	/** @param payload datos del tipo: requestId, activityId, commentId, reaction, itemId, title, hobby, reason */
	record NotificationView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String type,
			ActorView actor, @Schema(requiredMode = REQUIRED) Map<String, Object> payload,
			@Schema(requiredMode = REQUIRED) boolean read, @Schema(requiredMode = REQUIRED) Instant createdAt) {
	}

	record NotificationPage(@Schema(requiredMode = REQUIRED) List<NotificationView> content, String nextCursor,
			@Schema(requiredMode = REQUIRED) long unreadCount) {
	}

	record UnreadCount(@Schema(requiredMode = REQUIRED) long count) {
	}

	/** @param ids vacío o null = todas */
	record MarkReadRequest(List<UUID> ids) {
	}

	record NotificationPreferenceView(@Schema(requiredMode = REQUIRED) String type,
			@Schema(requiredMode = REQUIRED) boolean inApp) {
	}

	@GetMapping("/me/notifications")
	@Transactional(readOnly = true)
	NotificationPage listMyNotifications(@RequestParam(required = false) String cursor,
			@RequestParam(defaultValue = "20") int size, @RequestParam(defaultValue = "false") boolean unread) {
		UUID me = CurrentUser.id();
		int limit = Math.clamp(size, 1, 50);
		List<NotificationStore.Notification> rows = store.page(me, unread, parse(cursor), limit + 1);
		boolean more = rows.size() > limit;
		List<NotificationStore.Notification> page = more ? rows.subList(0, limit) : rows;
		Map<UUID, PublicUser> actors = users
			.byIds(page.stream().map(NotificationStore.Notification::actorId).filter(a -> a != null).toList());
		List<NotificationView> views = page.stream().map(n -> {
			PublicUser a = n.actorId() == null ? null : actors.get(n.actorId());
			ActorView actor = a == null ? null
					: new ActorView(a.username(), a.displayName(),
							a.avatarFileId() == null ? null : "/api/v1/files/" + a.avatarFileId());
			return new NotificationView(n.id(), n.type(), actor, n.payload(), n.readAt() != null, n.createdAt());
		}).toList();
		return new NotificationPage(views, more ? page.getLast().id().toString() : null, store.unreadCount(me));
	}

	@GetMapping("/me/notifications/unread-count")
	UnreadCount countMyUnreadNotifications() {
		return new UnreadCount(store.unreadCount(CurrentUser.id()));
	}

	@PostMapping("/me/notifications/read")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Transactional
	void markNotificationsRead(@RequestBody(required = false) MarkReadRequest r) {
		UUID me = CurrentUser.id();
		store.markRead(me, r == null ? null : r.ids(), clock.instant());
		stream.push(me, store.unreadCount(me));
	}

	/**
	 * Stream de Server-Sent Events con el contador de no leídas: evento {@code unread}
	 * {@code {"count": n}} al conectar y cada vez que cambia (ADR-044).
	 */
	@GetMapping(value = "/me/notifications/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	SseEmitter streamMyNotifications() {
		UUID me = CurrentUser.id();
		return stream.subscribe(me, store.unreadCount(me));
	}

	@GetMapping("/me/notification-preferences")
	List<NotificationPreferenceView> getMyNotificationPreferences() {
		Map<String, Boolean> saved = store.preferences(CurrentUser.id());
		return Arrays.stream(NotificationType.values())
			.map(t -> new NotificationPreferenceView(t.name(), saved.getOrDefault(t.name(), true)))
			.toList();
	}

	@PutMapping("/me/notification-preferences")
	@Transactional
	List<NotificationPreferenceView> updateMyNotificationPreferences(
			@RequestBody List<NotificationPreferenceView> preferences) {
		UUID me = CurrentUser.id();
		for (NotificationPreferenceView p : preferences) {
			NotificationType type;
			try {
				type = NotificationType.valueOf(p.type());
			}
			catch (IllegalArgumentException | NullPointerException ex) {
				throw ApiException.badRequest("validation", "Unknown notification type: " + p.type());
			}
			store.setPreference(me, type, p.inApp());
		}
		return getMyNotificationPreferences();
	}

	@Scheduled(cron = "0 45 3 * * *")
	@Transactional
	public void purgeOldNotifications() {
		store.deleteReadBefore(clock.instant().minus(RETENTION));
	}

	private static UUID parse(String cursor) {
		if (cursor == null || cursor.isBlank()) {
			return null;
		}
		try {
			return UUID.fromString(cursor);
		}
		catch (IllegalArgumentException ex) {
			throw ApiException.badRequest("validation", "cursor: invalid");
		}
	}

}
