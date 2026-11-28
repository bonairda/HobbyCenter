package com.hobbycenter.notification.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.UserContacts;
import com.hobbycenter.identity.UserContacts.Contact;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.notification.internal.NotificationMessages.Message;
import com.hobbycenter.notification.internal.NotificationStore.Notification;
import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.shared.digest.DigestSource;
import com.hobbycenter.shared.digest.DigestSource.DigestSection;
import com.hobbycenter.shared.mail.EmailSender;
import com.hobbycenter.shared.mail.EmailSender.EmailMessage;

/**
 * Resumen por email (diario o semanal, opción del usuario; desactivado por defecto): los avisos
 * sin leer y las novedades de lo que sigue (comunidades, personas y tiendas, cada módulo con su
 * {@link DigestSource}; ADR-083). Se revisa cada hora; si no hay nada nuevo desde el último
 * resumen, no se envía.
 */
@Component
class DigestJob {

	private static final Logger log = LoggerFactory.getLogger(DigestJob.class);

	private static final int MAX_ITEMS = 20;

	/** Entradas por sección en el correo. */
	private static final int SECTION_ENTRIES = 5;

	private final NotificationStore store;

	private final NotificationMessages messages;

	private final UserContacts contacts;

	private final UserDirectory users;

	private final EmailSender email;

	private final Clock clock;

	private final List<DigestSource> sources;

	DigestJob(NotificationStore store, NotificationMessages messages, UserContacts contacts, UserDirectory users,
			EmailSender email, Clock clock, List<DigestSource> sources) {
		this.store = store;
		this.messages = messages;
		this.contacts = contacts;
		this.users = users;
		this.email = email;
		this.clock = clock;
		this.sources = sources.stream().sorted(Comparator.comparingInt(DigestSource::order)).toList();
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

	/** Lo que llevaría el próximo resumen: avisos sin leer y novedades de lo que sigue. */
	record Content(List<Notification> unread, List<DigestSection> sections) {

		boolean isEmpty() {
			return unread.isEmpty() && sections.isEmpty();
		}

	}

	Content content(UUID userId, Instant since, String language) {
		List<Notification> unread = store.unreadSince(userId, since, MAX_ITEMS);
		List<DigestSection> sections = sources.stream()
			.map(s -> {
				try {
					return s.section(userId, since, language, SECTION_ENTRIES);
				}
				catch (RuntimeException ex) {
					// Una sección que falla no impide el resto del resumen
					log.warn("Digest section {} for {} failed: {}", s.getClass().getSimpleName(), userId,
							ex.getMessage());
					return Optional.<DigestSection>empty();
				}
			})
			.flatMap(Optional::stream)
			.toList();
		return new Content(unread, sections);
	}

	/** Desde cuándo cuenta el próximo resumen. */
	Instant since(UUID userId, Duration period, Instant now) {
		Instant last = store.lastDigest(userId);
		return last != null ? last : now.minus(period);
	}

	/** Envía el resumen de un usuario (si tiene algo nuevo) y marca la fecha. */
	boolean send(UUID userId, Duration period, Instant now) {
		Contact contact = contacts.contact(userId).orElse(null);
		if (contact == null) {
			store.digestSent(userId, now);
			return false;
		}
		Content content = content(userId, since(userId, period, now), contact.language());
		if (content.isEmpty()) {
			store.digestSent(userId, now);
			return false;
		}
		boolean en = "en".equals(contact.language());
		List<Message> lines = render(content.unread(), contact.language());
		Message head = content.unread().isEmpty()
				? new Message(en ? "Your HobbyCenter digest" : "Tu resumen de HobbyCenter",
						en ? "News from what you follow." : "Novedades de lo que sigues.", messages.url("/"))
				: messages.digest(content.unread().size(), contact.language());

		StringBuilder html = new StringBuilder("<p>").append(Html.escape(head.body())).append("</p>");
		StringBuilder text = new StringBuilder(head.title()).append("\n\n").append(head.body()).append('\n');
		if (!lines.isEmpty()) {
			html.append("<ul>");
			for (Message m : lines) {
				html.append("<li style=\"margin:6px 0\"><a href=\"")
					.append(Html.escape(m.url()))
					.append("\">")
					.append(Html.escape(m.title()))
					.append("</a></li>");
				text.append("- ").append(m.title()).append(' ').append(m.url()).append('\n');
			}
			html.append("</ul>");
		}
		for (DigestSection section : content.sections()) {
			html.append("<h3 style=\"margin:20px 0 6px;font-size:16px\">")
				.append(Html.escape(section.title()))
				.append("</h3><ul>");
			text.append('\n').append(section.title()).append('\n');
			for (DigestSource.DigestEntry e : section.entries()) {
				String url = messages.url(e.path());
				html.append("<li style=\"margin:6px 0\"><a href=\"")
					.append(Html.escape(url))
					.append("\">")
					.append(Html.escape(e.title()))
					.append("</a>");
				if (e.detail() != null) {
					html.append(" <span style=\"color:#666\">· ").append(Html.escape(e.detail())).append("</span>");
				}
				html.append("</li>");
				text.append("- ")
					.append(e.title())
					.append(e.detail() == null ? "" : " · " + e.detail())
					.append(' ')
					.append(url)
					.append('\n');
			}
			html.append("</ul>");
			int more = section.total() - section.entries().size();
			if (more > 0) {
				html.append("<p style=\"color:#666\">").append(en ? "And " + more + " more." : "Y " + more + " más.")
					.append("</p>");
			}
		}

		String unsubscribeUrl = messages.unsubscribePageUrl(userId, TemplateStore.DIGEST);
		text.append('\n').append(en ? "Stop the digest: " : "Dejar de recibir el resumen: ").append(unsubscribeUrl);
		String footer = (en ? "Digest frequency: " : "Frecuencia del resumen: ") + "<a href=\""
				+ Html.escape(messages.preferencesUrl()) + "\">" + (en ? "notification settings" : "ajustes de notificaciones")
				+ "</a> · <a href=\"" + Html.escape(unsubscribeUrl) + "\">"
				+ (en ? "Unsubscribe" : "Darme de baja") + "</a>.";
		email.deliver(new EmailMessage(contact.email(), head.title(), text.toString(),
				messages.html(head.title(), html.toString(),
						content.unread().isEmpty() ? (en ? "Open HobbyCenter" : "Abrir HobbyCenter")
								: (en ? "Open notifications" : "Ver notificaciones"),
						head.url(), footer),
				messages.unsubscribeHeaders(userId, TemplateStore.DIGEST)));
		store.digestSent(userId, now);
		return true;
	}

	/** Título y enlace de cada aviso, en el idioma de la persona. */
	List<Message> render(List<Notification> unread, String language) {
		Map<UUID, PublicUser> actors = users.byIds(unread.stream()
			.map(Notification::actorId)
			.filter(java.util.Objects::nonNull)
			.collect(Collectors.toSet()));
		return unread.stream().map(n -> {
			PublicUser a = n.actorId() == null ? null : actors.get(n.actorId());
			return messages.render(n, a == null ? null : a.displayName() != null ? a.displayName() : a.username(),
					a == null ? null : a.username(), language);
		}).toList();
	}

}
