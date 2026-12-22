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

import com.hobbycenter.shared.cluster.ClusterLock;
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

	private final DeliveryStore deliveries;

	private final WebPushSender push;

	private final PushTestService test;

	NotificationController(NotificationStore store, UserDirectory users, Clock clock, NotificationStream stream,
			DeliveryStore deliveries, WebPushSender push,
			PushTestService test) {
		this.test = test;
		this.deliveries = deliveries;
		this.push = push;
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

	/** @param email / push activado por canal (push solo llega si hay una suscripción del navegador) */
	record NotificationPreferenceView(@Schema(requiredMode = REQUIRED) String type,
			@Schema(requiredMode = REQUIRED) boolean inApp, Boolean email, Boolean push) {
	}

	/** @param digest NONE, DAILY o WEEKLY */
	/** @param groupEmails con resumen activo, los avisos van en él y no en un email cada uno */
	record NotificationSettingsView(@Schema(requiredMode = REQUIRED) String digest, Boolean groupEmails) {
	}

	/**
	 * @param publicKey clave VAPID para suscribirse (null si Web Push no está configurado)
	 * @param mobile el servidor puede enviar avisos a la app móvil (Firebase)
	 */
	record PushConfigView(@Schema(requiredMode = REQUIRED) boolean enabled, String publicKey,
			@Schema(requiredMode = REQUIRED) boolean mobile) {
	}

	record PushSubscriptionRequest(@jakarta.validation.constraints.NotBlank String endpoint,
			@jakarta.validation.constraints.NotNull Map<String, String> keys) {
	}

	record DeviceRemoveRequest(@jakarta.validation.constraints.NotBlank String endpoint) {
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
							a.avatarFileId() == null ? null : com.hobbycenter.files.FileCatalog.thumbUrl(a.avatarFileId()));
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
			.filter(t -> !t.mandatory)
			// Los avisos de solicitudes nuevas y cerradas solo los recibe quien las atiende
			.filter(t -> (t != NotificationType.SUPPORT_NEW && t != NotificationType.SUPPORT_CLOSED)
					|| CurrentUser.hasAuthority("support.manage"))
			.map(t -> new NotificationPreferenceView(t.name(), value(saved, t, NotificationStore.IN_APP),
					value(saved, t, NotificationStore.EMAIL), value(saved, t, NotificationStore.WEB_PUSH)))
			.toList();
	}

	private static boolean value(Map<String, Boolean> saved, NotificationType t, String channel) {
		return saved.getOrDefault(t.name() + ":" + channel, t.defaultFor(channel));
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
			store.setPreference(me, type, NotificationStore.IN_APP, p.inApp());
			if (p.email() != null) {
				store.setPreference(me, type, NotificationStore.EMAIL, p.email());
			}
			if (p.push() != null) {
				store.setPreference(me, type, NotificationStore.WEB_PUSH, p.push());
			}
		}
		return getMyNotificationPreferences();
	}

	@GetMapping("/me/notification-settings")
	NotificationSettingsView getMyNotificationSettings() {
		UUID user = CurrentUser.id();
		return new NotificationSettingsView(store.digest(user), store.groupEmailsSetting(user));
	}

	@PutMapping("/me/notification-settings")
	@Transactional
	NotificationSettingsView updateMyNotificationSettings(@RequestBody NotificationSettingsView r) {
		String digest = r.digest() == null ? "" : r.digest();
		if (!List.of("NONE", "DAILY", "WEEKLY").contains(digest)) {
			throw ApiException.badRequest("validation", "digest: NONE, DAILY or WEEKLY");
		}
		boolean group = Boolean.TRUE.equals(r.groupEmails());
		store.setDigest(CurrentUser.id(), digest, group);
		return new NotificationSettingsView(digest, group);
	}

	/** Configuración pública de Web Push (clave VAPID). */
	@GetMapping("/notifications/push-config")
	PushConfigView getPushConfig() {
		boolean enabled = push.enabled() && store.channelEnabled(NotificationStore.WEB_PUSH);
		return new PushConfigView(enabled, enabled ? push.publicKey() : null, test.mobileEnabled());
	}

	/** Aviso de prueba a los navegadores y móviles propios, con el motivo si no sale. */
	@PostMapping("/me/devices/test")
	PushTestService.PushTestResult sendTestPush() {
		return test.send(CurrentUser.id());
	}

	/** Alta de la suscripción Web Push de este navegador (idempotente por endpoint). */
	@PostMapping("/me/devices")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void registerMyDevice(@jakarta.validation.Valid @RequestBody PushSubscriptionRequest r,
			@org.springframework.web.bind.annotation.RequestHeader(name = "User-Agent", required = false) String userAgent) {
		String p256dh = r.keys().get("p256dh");
		String auth = r.keys().get("auth");
		if (!r.endpoint().startsWith("https://") || p256dh == null || auth == null || r.endpoint().length() > 1000) {
			throw ApiException.badRequest("validation", "Invalid push subscription");
		}
		deliveries.saveDevice(CurrentUser.id(), r.endpoint(), p256dh, auth, userAgent, clock.instant());
	}

	/** Token FCM de la app móvil (ADR-058); idempotente por token. */
	record MobileDeviceRequest(@jakarta.validation.constraints.NotBlank String platform,
			@jakarta.validation.constraints.NotBlank String token) {
	}

	@PostMapping("/me/devices/mobile")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void registerMyMobileDevice(@jakarta.validation.Valid @RequestBody MobileDeviceRequest r,
			@org.springframework.web.bind.annotation.RequestHeader(name = "User-Agent", required = false) String userAgent) {
		if (!List.of("ANDROID", "IOS").contains(r.platform()) || r.token().length() > 1000) {
			throw ApiException.badRequest("validation", "platform: ANDROID or IOS; token: maximum 1000 characters");
		}
		deliveries.saveMobileDevice(CurrentUser.id(), r.platform(), r.token().strip(), userAgent, clock.instant());
	}

	/** Baja del token de este móvil (al cerrar sesión en la app). */
	@PostMapping("/me/devices/mobile/remove")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeMyMobileDevice(@jakarta.validation.Valid @RequestBody MobileDeviceRequest r) {
		deliveries.deleteDevice(CurrentUser.id(), r.token().strip());
	}

	@PostMapping("/me/devices/remove")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void removeMyDevice(@jakarta.validation.Valid @RequestBody DeviceRemoveRequest r) {
		deliveries.deleteDevice(CurrentUser.id(), r.endpoint());
	}

	@Scheduled(cron = "0 45 3 * * *")
	@Transactional
	public void purgeOldNotifications() {
		// Una sola instancia a la vez (ADR-054)
		ClusterLock.exclusively("notification.purge", java.time.Duration.ofMinutes(10), () -> {
			store.deleteReadBefore(clock.instant().minus(RETENTION));
		});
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
