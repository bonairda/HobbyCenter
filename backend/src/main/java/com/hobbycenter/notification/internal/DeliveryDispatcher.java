package com.hobbycenter.notification.internal;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.UserContacts;
import com.hobbycenter.identity.UserContacts.Contact;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.notification.internal.DeliveryStore.Delivery;
import com.hobbycenter.notification.internal.DeliveryStore.Device;
import com.hobbycenter.notification.internal.NotificationMessages.Message;
import com.hobbycenter.notification.internal.NotificationStore.Notification;
import com.hobbycenter.shared.mail.EmailSender;
import com.hobbycenter.shared.mail.EmailSender.EmailMessage;

import tools.jackson.databind.json.JsonMapper;

/**
 * Procesa las entregas pendientes por email y Web Push (ADR-045) cada pocos segundos,
 * con reintentos y espera creciente. Antes de enviar vuelve a comprobar el canal global y
 * la preferencia del usuario, por si cambiaron desde que se creó la entrega.
 */
@Component
class DeliveryDispatcher {

	private static final Logger log = LoggerFactory.getLogger(DeliveryDispatcher.class);

	private static final int BATCH = 50;

	private final DeliveryStore deliveries;

	private final NotificationStore notifications;

	private final NotificationMessages messages;

	private final UserContacts contacts;

	private final UserDirectory users;

	private final EmailSender email;

	private final WebPushSender push;

	private final FcmSender fcm;

	private final NotificationProperties props;

	private final JsonMapper json;

	private final Clock clock;

	DeliveryDispatcher(DeliveryStore deliveries, NotificationStore notifications, NotificationMessages messages,
			UserContacts contacts, UserDirectory users, EmailSender email, WebPushSender push,
			NotificationProperties props, JsonMapper json, Clock clock, FcmSender fcm) {
		this.fcm = fcm;
		this.deliveries = deliveries;
		this.notifications = notifications;
		this.messages = messages;
		this.contacts = contacts;
		this.users = users;
		this.email = email;
		this.push = push;
		this.props = props;
		this.json = json;
		this.clock = clock;
	}

	@Scheduled(fixedDelayString = "${hobbycenter.notification.dispatch-delay:15s}", initialDelayString = "20s")
	public void dispatchPending() {
		List<Delivery> batch;
		do {
			batch = deliveries.claim(clock.instant(), BATCH);
			batch.forEach(this::process);
		}
		while (batch.size() == BATCH);
	}

	void process(Delivery d) {
		try {
			Optional<Notification> found = notifications.find(d.notificationId());
			boolean accountNotice = found
				.map(n -> NotificationType.ACCOUNT_SUSPENDED.name().equals(n.type())
						|| NotificationType.ACCOUNT_CHANGED.name().equals(n.type()))
				.orElse(false);
			Optional<Contact> contact = accountNotice ? contacts.accountContact(d.recipientId())
					: contacts.contact(d.recipientId());
			if (found.isEmpty() || contact.isEmpty()) {
				deliveries.skipped(d.id(), "Notification or recipient no longer available");
				return;
			}
			Notification n = found.get();
			NotificationType type = NotificationType.valueOf(n.type());
			if (!notifications.channelEnabled(d.channel()) || !notifications.enabled(d.recipientId(), type, d.channel())) {
				deliveries.skipped(d.id(), "Channel disabled");
				return;
			}
			if (n.readAt() != null) {
				deliveries.skipped(d.id(), "Already read");
				return;
			}
			// Quien agrupa los avisos los recibe en el resumen, no uno a uno (ADR-083)
			if (NotificationStore.EMAIL.equals(d.channel()) && !accountNotice
					&& notifications.groupsEmails(d.recipientId())) {
				deliveries.skipped(d.id(), "Grouped in digest");
				return;
			}
			PublicUser actor = n.actorId() == null ? null : users.byId(n.actorId()).orElse(null);
			String actorName = actor == null ? null : actor.displayName() != null ? actor.displayName() : actor.username();
			String actorUsername = actor == null ? null : actor.username();
			Message message = messages.render(n, actorName, actorUsername, contact.get().language());
			switch (d.channel()) {
				case NotificationStore.EMAIL -> sendEmail(d, contact.get(), message, n.type());
				case NotificationStore.WEB_PUSH -> sendPush(d, message, NotificationMessages.path(n, actorUsername));
				case NotificationStore.MOBILE_PUSH -> sendMobile(d, message, NotificationMessages.path(n, actorUsername));
				default -> deliveries.skipped(d.id(), "Unsupported channel");
			}
		}
		catch (RuntimeException ex) {
			log.info("Delivery {} ({}) failed: {}", d.id(), d.channel(), ex.getMessage());
			deliveries.failed(d, ex.getMessage(), props.maxAttempts(), clock.instant());
		}
	}

	/** Email con enlace de baja de este tipo de aviso y cabeceras de baja en un clic (RFC 8058). */
	private void sendEmail(Delivery d, Contact to, Message m, String type) {
		boolean en = "en".equals(to.language());
		String unsubscribeUrl = messages.unsubscribePageUrl(to.id(), type);
		String footer = (en ? "You get this email because of your notification settings. " : "Recibes este email por tus ajustes de notificaciones. ")
				+ "<a href=\"" + Html.escape(messages.preferencesUrl()) + "\">" + (en ? "Change them" : "Cámbialos")
				+ "</a> · <a href=\"" + Html.escape(unsubscribeUrl) + "\">"
				+ (en ? "Stop these emails" : "No recibir estos emails") + "</a>.";
		String text = m.title() + "\n\n" + m.body() + "\n\n" + m.url() + "\n\n"
				+ (en ? "Stop these emails: " : "No recibir estos emails: ") + unsubscribeUrl;
		String html = messages.html(m.title(), "<p>" + Html.escape(m.body()) + "</p>", en ? "Open" : "Abrir",
				m.url(), footer);
		email.deliver(new EmailMessage(to.email(), m.title(), text, html, messages.unsubscribeHeaders(to.id(), type)));
		deliveries.sent(d.id(), clock.instant());
	}

	/**
	 * Envía a todas las suscripciones del usuario. Las que el servicio da por caducadas
	 * (404/410) se borran. Con al menos un envío aceptado, la entrega queda enviada.
	 */
	private void sendPush(Delivery d, Message m, String path) {
		if (!push.enabled()) {
			deliveries.skipped(d.id(), "Web Push not configured");
			return;
		}
		List<Device> devices = deliveries.devices(d.recipientId());
		if (devices.isEmpty()) {
			deliveries.skipped(d.id(), "No push subscriptions");
			return;
		}
		byte[] payload = payload(m, path);
		int ok = 0;
		String lastError = null;
		for (Device device : devices) {
			try {
				WebPushSender.Result result = push.send(device.endpoint(), device.p256dh(), device.auth(), payload);
				if (result.ok()) {
					ok++;
				}
				else if (result.gone()) {
					deliveries.deleteDevice(device.id());
				}
				else {
					lastError = "Push service responded " + result.status() + ": " + result.body();
				}
			}
			catch (IllegalArgumentException ex) {
				// Claves de la suscripción inválidas: no tiene arreglo
				deliveries.deleteDevice(device.id());
			}
		}
		if (ok > 0) {
			deliveries.sent(d.id(), clock.instant());
		}
		else if (lastError != null) {
			throw new IllegalStateException(lastError);
		}
		else {
			deliveries.skipped(d.id(), "All push subscriptions expired");
		}
	}

	/**
	 * Envía a todos los móviles del usuario por FCM (ADR-058); los tokens caducados se borran.
	 * Con al menos un envío aceptado, la entrega queda enviada.
	 */
	private void sendMobile(Delivery d, Message m, String path) {
		if (!fcm.enabled()) {
			deliveries.skipped(d.id(), "FCM not configured");
			return;
		}
		List<DeliveryStore.MobileDevice> devices = deliveries.mobileDevices(d.recipientId());
		if (devices.isEmpty()) {
			deliveries.skipped(d.id(), "No mobile devices");
			return;
		}
		int ok = 0;
		String lastError = null;
		for (DeliveryStore.MobileDevice device : devices) {
			FcmSender.Result result = fcm.send(device.token(), m.title(), m.body(), path);
			if (result.ok()) {
				ok++;
			}
			else if (result.gone()) {
				deliveries.deleteDevice(device.id());
			}
			else {
				lastError = "FCM responded " + result.status() + ": " + result.body();
			}
		}
		if (ok > 0) {
			deliveries.sent(d.id(), clock.instant());
		}
		else if (lastError != null) {
			throw new IllegalStateException(lastError);
		}
		else {
			deliveries.skipped(d.id(), "All mobile devices expired");
		}
	}

	/** Formato que entiende el service worker de Angular (abre la URL al pulsar). */
	private byte[] payload(Message m, String path) {
		Map<String, Object> notification = new LinkedHashMap<>();
		notification.put("title", m.title());
		notification.put("body", m.body());
		notification.put("icon", "/icons/icon-192x192.png");
		notification.put("data", Map.of("onActionClick",
				Map.of("default", Map.of("operation", "navigateLastFocusedOrOpen", "url", path))));
		return json.writeValueAsString(Map.of("notification", notification)).getBytes(StandardCharsets.UTF_8);
	}

}
