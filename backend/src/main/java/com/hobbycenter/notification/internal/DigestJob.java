package com.hobbycenter.notification.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.identity.UserContacts;
import com.hobbycenter.identity.UserContacts.Contact;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.notification.internal.NotificationMessages.Message;
import com.hobbycenter.notification.internal.NotificationStore.Notification;
import com.hobbycenter.shared.mail.EmailSender;
import com.hobbycenter.shared.mail.EmailSender.EmailMessage;

/**
 * Resumen por email de las notificaciones sin leer (diario o semanal, opción del
 * usuario; desactivado por defecto). Se revisa cada hora; si no hay nada nuevo sin leer
 * desde el último resumen, no se envía.
 */
@Component
class DigestJob {

	private static final Logger log = LoggerFactory.getLogger(DigestJob.class);

	private static final int MAX_ITEMS = 20;

	private final NotificationStore store;

	private final NotificationMessages messages;

	private final UserContacts contacts;

	private final UserDirectory users;

	private final EmailSender email;

	private final Clock clock;

	DigestJob(NotificationStore store, NotificationMessages messages, UserContacts contacts, UserDirectory users,
			EmailSender email, Clock clock) {
		this.store = store;
		this.messages = messages;
		this.contacts = contacts;
		this.users = users;
		this.email = email;
		this.clock = clock;
	}

	@Scheduled(cron = "${hobbycenter.notification.digest-cron:0 0 * * * *}")
	public void sendDue() {
		// Una sola instancia a la vez (ADR-054)
		ClusterLock.exclusively("notification.digest", java.time.Duration.ofMinutes(30), () -> {
			Instant now = clock.instant();
			// Un poco de margen para que el resumen diario no se retrase una hora cada día
			run("DAILY", now.minus(Duration.ofHours(23)), now);
			run("WEEKLY", now.minus(Duration.ofDays(7)).plus(Duration.ofHours(1)), now);
		});
	}

	private void run(String digest, Instant before, Instant now) {
		for (UUID userId : store.digestDue(digest, before)) {
			try {
				send(userId, "WEEKLY".equals(digest) ? Duration.ofDays(7) : Duration.ofDays(1), now);
			}
			catch (RuntimeException ex) {
				log.warn("Digest for {} failed: {}", userId, ex.getMessage());
			}
		}
	}

	/** Envía el resumen de un usuario (si tiene algo nuevo sin leer) y marca la fecha. */
	boolean send(UUID userId, Duration period, Instant now) {
		Instant last = store.lastDigest(userId);
		Instant since = last != null ? last : now.minus(period);
		List<Notification> unread = store.unreadSince(userId, since, MAX_ITEMS);
		Contact contact = contacts.contact(userId).orElse(null);
		if (unread.isEmpty() || contact == null) {
			store.digestSent(userId, now);
			return false;
		}
		boolean en = "en".equals(contact.language());
		Map<UUID, PublicUser> actors = users.byIds(unread.stream()
			.map(Notification::actorId)
			.filter(java.util.Objects::nonNull)
			.collect(Collectors.toSet()));
		List<Message> lines = unread.stream().map(n -> {
			PublicUser a = n.actorId() == null ? null : actors.get(n.actorId());
			return messages.render(n, a == null ? null : a.displayName() != null ? a.displayName() : a.username(),
					a == null ? null : a.username(), contact.language());
		}).toList();
		NotificationMessages.Message head = messages.digest(unread.size(), contact.language());
		String list = lines.stream()
			.map(m -> "<li style=\"margin:6px 0\"><a href=\"" + Html.escape(m.url()) + "\">"
					+ Html.escape(m.title()) + "</a></li>")
			.collect(Collectors.joining("", "<p>" + Html.escape(head.body()) + "</p><ul>", "</ul>"));
		String unsubscribeUrl = messages.unsubscribePageUrl(userId, TemplateStore.DIGEST);
		String text = head.title() + "\n\n" + head.body() + "\n"
				+ lines.stream().map(m -> "- " + m.title() + " " + m.url()).collect(Collectors.joining("\n"))
				+ "\n\n" + (en ? "Stop the digest: " : "Dejar de recibir el resumen: ") + unsubscribeUrl;
		String footer = (en ? "Digest frequency: " : "Frecuencia del resumen: ") + "<a href=\""
				+ Html.escape(messages.preferencesUrl()) + "\">" + (en ? "notification settings" : "ajustes de notificaciones")
				+ "</a> · <a href=\"" + Html.escape(unsubscribeUrl) + "\">"
				+ (en ? "Unsubscribe" : "Darme de baja") + "</a>.";
		email.deliver(new EmailMessage(contact.email(), head.title(), text,
				messages.html(head.title(), list, en ? "Open notifications" : "Ver notificaciones", head.url(), footer),
				messages.unsubscribeHeaders(userId, TemplateStore.DIGEST)));
		store.digestSent(userId, now);
		return true;
	}

}
