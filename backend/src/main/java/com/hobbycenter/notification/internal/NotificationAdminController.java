package com.hobbycenter.notification.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * Administración de notificaciones (/admin/notifications) y baja de emails en un clic.
 * Canales globales, textos de email y push, y estadísticas de entregas (ADR-045).
 */
@RestController
@RequestMapping("/api/v1")
class NotificationAdminController {

	/** Ámbitos de baja: cada tipo de notificación y el resumen. */
	private static final List<String> SCOPES = java.util.stream.Stream
		.concat(java.util.Arrays.stream(NotificationType.values()).map(Enum::name), java.util.stream.Stream.of(TemplateStore.DIGEST))
		.toList();

	private final JdbcClient jdbc;

	private final TemplateStore templates;

	private final NotificationStore store;

	private final UnsubscribeTokens tokens;

	private final WebPushSender push;

	private final FcmSender fcm;

	private final Clock clock;

	NotificationAdminController(JdbcClient jdbc, TemplateStore templates, NotificationStore store,
			UnsubscribeTokens tokens, WebPushSender push, Clock clock, FcmSender fcm) {
		this.fcm = fcm;
		this.jdbc = jdbc;
		this.templates = templates;
		this.store = store;
		this.tokens = tokens;
		this.push = push;
		this.clock = clock;
	}

	/** @param configured el canal puede funcionar (p.ej. WEB_PUSH necesita claves VAPID) */
	record NotificationChannelView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) boolean enabled,
			@Schema(requiredMode = REQUIRED) boolean configured) {
	}

	record NotificationChannelRequest(boolean enabled) {
	}

	record NotificationTemplateView(@Schema(requiredMode = REQUIRED) String code,
			@Schema(requiredMode = REQUIRED) Map<String, String> title,
			@Schema(requiredMode = REQUIRED) Map<String, String> body, @Schema(requiredMode = REQUIRED) Instant updatedAt) {
	}

	record NotificationTemplateRequest(@NotNull Map<String, String> title, @NotNull Map<String, String> body) {
	}

	/** Entregas de los últimos 7 días por canal y estado. */
	record DeliveryStatsView(@Schema(requiredMode = REQUIRED) String channel,
			@Schema(requiredMode = REQUIRED) String status, @Schema(requiredMode = REQUIRED) long count) {
	}

	/** @param scope tipo de aviso o DIGEST del que se dio de baja */
	record UnsubscribeView(@Schema(requiredMode = REQUIRED) String scope) {
	}

	// --- Canales ---------------------------------------------------------------------------

	@GetMapping("/admin/notification-channels")
	@PreAuthorize("hasAuthority('config.read')")
	List<NotificationChannelView> listNotificationChannels() {
		return jdbc.sql("SELECT code, enabled FROM notification_channels ORDER BY code")
			.query((rs, n) -> new NotificationChannelView(rs.getString("code"), rs.getBoolean("enabled"),
					configured(rs.getString("code"))))
			.list();
	}

	@PutMapping("/admin/notification-channels/{code}")
	@PreAuthorize("hasAuthority('config.write')")
	@Transactional
	NotificationChannelView updateNotificationChannel(@PathVariable String code, @RequestBody NotificationChannelRequest r) {
		if (NotificationStore.IN_APP.equals(code) && !r.enabled()) {
			throw ApiException.unprocessable("channel-required", "The in-app inbox cannot be disabled");
		}
		int updated = jdbc.sql("UPDATE notification_channels SET enabled = :e WHERE code = :c")
			.param("e", r.enabled())
			.param("c", code)
			.update();
		if (updated == 0) {
			throw ApiException.notFound("Channel");
		}
		return new NotificationChannelView(code, r.enabled(), configured(code));
	}

	private boolean configured(String code) {
		return switch (code) {
			case NotificationStore.WEB_PUSH -> push.enabled();
			case NotificationStore.MOBILE_PUSH -> fcm.enabled();
			default -> true;
		};
	}

	@GetMapping("/admin/notification-stats")
	@PreAuthorize("hasAuthority('config.read')")
	List<DeliveryStatsView> getNotificationStats() {
		return jdbc.sql("""
				SELECT channel, status, count(*) AS n FROM notification_deliveries
				WHERE created_at > :since GROUP BY channel, status ORDER BY channel, status
				""")
			.param("since", java.sql.Timestamp.from(clock.instant().minus(Duration.ofDays(7))))
			.query((rs, n) -> new DeliveryStatsView(rs.getString("channel"), rs.getString("status"), rs.getLong("n")))
			.list();
	}

	// --- Plantillas -------------------------------------------------------------------------

	@GetMapping("/admin/notification-templates")
	@PreAuthorize("hasAuthority('config.read')")
	List<NotificationTemplateView> listNotificationTemplates() {
		return templates.all().stream().map(t -> new NotificationTemplateView(t.code(), t.title(), t.body(), t.updatedAt())).toList();
	}

	@PutMapping("/admin/notification-templates/{code}")
	@PreAuthorize("hasAuthority('config.write')")
	@Transactional
	NotificationTemplateView updateNotificationTemplate(@PathVariable String code, @jakarta.validation.Valid @RequestBody NotificationTemplateRequest r) {
		Map<String, String> title = I18n.validate("title", r.title(), true);
		Map<String, String> body = I18n.validate("body", r.body(), true);
		if (title.values().stream().anyMatch(v -> v.length() > 200)
				|| body.values().stream().anyMatch(v -> v.length() > 1000)) {
			throw ApiException.badRequest("validation", "title: maximum 200 characters; body: maximum 1000");
		}
		templates.update(code, title, body, CurrentUser.id(), clock.instant());
		return templates.find(code)
			.map(t -> new NotificationTemplateView(t.code(), t.title(), t.body(), t.updatedAt()))
			.orElseThrow(() -> ApiException.notFound("Template"));
	}

	// --- Baja en un clic (público) ------------------------------------------------------------

	/** Qué email desactiva un enlace de baja (para la página de confirmación). */
	@GetMapping("/notifications/unsubscribe")
	UnsubscribeView describeUnsubscribe(@RequestParam String token) {
		return new UnsubscribeView(scope(token).scope());
	}

	/**
	 * Baja de un email: desactiva ese tipo por email (o el resumen). Sirve también como
	 * destino de {@code List-Unsubscribe-Post} (RFC 8058), que envía un formulario.
	 */
	@PostMapping("/notifications/unsubscribe")
	@Transactional
	UnsubscribeView unsubscribeEmail(@RequestParam String token) {
		UnsubscribeTokens.Scope scope = scope(token);
		if (TemplateStore.DIGEST.equals(scope.scope())) {
			store.setDigest(scope.userId(), "NONE");
		}
		else {
			store.setPreference(scope.userId(), NotificationType.valueOf(scope.scope()), NotificationStore.EMAIL, false);
		}
		return new UnsubscribeView(scope.scope());
	}

	private UnsubscribeTokens.Scope scope(String token) {
		Optional<UnsubscribeTokens.Scope> scope = tokens.verify(token);
		if (scope.isEmpty() || !SCOPES.contains(scope.get().scope())) {
			throw ApiException.badRequest("invalid-token", "Invalid unsubscribe link");
		}
		return scope.get();
	}

}
