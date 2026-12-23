package com.hobbycenter.notification.internal;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.entitlements.EntitlementGranted;
import com.hobbycenter.entitlements.PlanGiven;
import com.hobbycenter.identity.events.IdentityEvents.MfaDisabled;
import com.hobbycenter.identity.events.IdentityEvents.UserRolesChanged;
import com.hobbycenter.identity.events.IdentityEvents.UserSessionsRevoked;
import com.hobbycenter.identity.events.IdentityEvents.UserStatusChanged;
import com.hobbycenter.shops.ShopEvents.ShopReviewed;

/**
 * Lo que el equipo da o cambia en la cuenta de alguien (ADR-266): esa persona se entera siempre. El aviso
 * lleva la frase entera en los dos idiomas ({@code change}) y adónde ir ({@code route}).
 */
@Component
class AccountChangeListeners {

	private static final ZoneId ZONE = ZoneId.of("Europe/Madrid");

	private final NotificationListeners notifications;

	AccountChangeListeners(NotificationListeners notifications) {
		this.notifications = notifications;
	}

	@ApplicationModuleListener
	void on(PlanGiven e) {
		String es = e.plan().get("es");
		String en = e.plan().get("en");
		String route = "/settings/subscription";
		switch (e.change()) {
			case STARTED -> tell(e.userId(), route,
					"Te hemos dado " + es + (e.endsAt() == null ? "" : " hasta el " + date(e.endsAt(), "es"))
							+ ". Ya puedes usar todas sus ventajas.",
					"We have given you " + en + (e.endsAt() == null ? "" : " until " + date(e.endsAt(), "en"))
							+ ". You can use all its benefits now.");
			case DATE_CHANGED -> tell(e.userId(), route,
					e.endsAt() == null ? "Tu " + es + " ya no tiene fecha de fin."
							: "Tu " + es + " dura ahora hasta el " + date(e.endsAt(), "es") + ".",
					e.endsAt() == null ? "Your " + en + " no longer has an end date."
							: "Your " + en + " now lasts until " + date(e.endsAt(), "en") + ".");
			case ENDED -> tell(e.userId(), route,
					"Tu " + es + " ha terminado. Vuelves al plan gratuito y no se borra nada.",
					"Your " + en + " has ended. You are back on the free plan and nothing is deleted.");
		}
	}

	@ApplicationModuleListener
	void on(EntitlementGranted e) {
		String untilEs = e.validUntil() == null ? "" : ", hasta el " + date(e.validUntil(), "es");
		String untilEn = e.validUntil() == null ? "" : ", until " + date(e.validUntil(), "en");
		String limitEs = !e.counted() ? "" : e.limit() == null ? " (sin límite)" : " (" + e.limit() + ")";
		String limitEn = !e.counted() ? "" : e.limit() == null ? " (no limit)" : " (" + e.limit() + ")";
		tell(e.userId(), "/settings/subscription",
				(e.enabled() ? "Te hemos activado: " : "Hemos desactivado en tu cuenta: ") + e.name().get("es")
						+ (e.enabled() ? limitEs : "") + untilEs + ".",
				(e.enabled() ? "We have turned on for you: " : "We have turned off on your account: ") + e.name().get("en")
						+ (e.enabled() ? limitEn : "") + untilEn + ".");
	}

	@ApplicationModuleListener
	void on(UserRolesChanged e) {
		Set<String> added = minus(e.newRoles(), e.oldRoles());
		Set<String> removed = minus(e.oldRoles(), e.newRoles());
		tell(e.userId(), "/", roles("Tienes un papel nuevo: ", added, e, "es", removed, "Ya no tienes el de: "),
				roles("You have a new role: ", added, e, "en", removed, "You no longer have: "));
	}

	@ApplicationModuleListener
	void on(UserStatusChanged e) {
		if (e.reported()) {
			return;
		}
		if ("SUSPENDED".equals(e.newStatus())) {
			tell(e.userId(), "/contact", "Hemos suspendido tu cuenta. Si crees que es un error, escríbenos.",
					"We have suspended your account. If you think this is a mistake, write to us.");
		}
		else if ("ACTIVE".equals(e.newStatus()) && "SUSPENDED".equals(e.oldStatus())) {
			tell(e.userId(), "/", "Tu cuenta vuelve a estar activa.", "Your account is active again.");
		}
	}

	@ApplicationModuleListener
	void on(MfaDisabled e) {
		if (!e.userId().equals(e.actorId())) {
			tell(e.userId(), "/settings/security",
					"Hemos quitado la verificación en dos pasos de tu cuenta. Puedes volver a ponerla cuando quieras.",
					"We have removed two-step verification from your account. You can set it up again anytime.");
		}
	}

	@ApplicationModuleListener
	void on(UserSessionsRevoked e) {
		if (!e.userId().equals(e.actorId())) {
			tell(e.userId(), "/settings/security",
					e.familyId() == null ? "Hemos cerrado tu sesión en todos tus dispositivos."
							: "Hemos cerrado tu sesión en uno de tus dispositivos.",
					e.familyId() == null ? "We have signed you out of all your devices."
							: "We have signed you out of one of your devices.");
		}
	}

	@ApplicationModuleListener
	void on(ShopReviewed e) {
		String es = switch (e.change()) {
			case "VERIFIED" -> "Tu tienda «%s» ya está verificada.";
			case "UNVERIFIED" -> "Tu tienda «%s» ya no está verificada.";
			case "SUSPENDED" -> "Hemos suspendido tu tienda «%s». Si crees que es un error, escríbenos.";
			default -> "Tu tienda «%s» vuelve a estar activa.";
		};
		String en = switch (e.change()) {
			case "VERIFIED" -> "Your shop “%s” is now verified.";
			case "UNVERIFIED" -> "Your shop “%s” is no longer verified.";
			case "SUSPENDED" -> "We have suspended your shop “%s”. If you think this is a mistake, write to us.";
			default -> "Your shop “%s” is active again.";
		};
		e.ownerIds()
			.forEach(owner -> tell(owner, "SUSPENDED".equals(e.change()) ? "/contact" : "/shops", es.formatted(e.name()),
					en.formatted(e.name())));
	}

	private void tell(UUID user, String route, String es, String en) {
		notifications.notify(user, NotificationType.ACCOUNT_CHANGED, null,
				Map.of("change", Map.of("es", es, "en", en), "route", route));
	}

	private static String roles(String gained, Set<String> added, UserRolesChanged e, String language,
			Set<String> removed, String lost) {
		return List.of(names(gained, added, e, language), names(lost, removed, e, language))
			.stream()
			.filter(s -> !s.isEmpty())
			.collect(Collectors.joining(" "));
	}

	private static String names(String lead, Collection<String> codes, UserRolesChanged e, String language) {
		return codes.isEmpty() ? "" : lead + codes.stream()
			.sorted()
			.map(c -> e.names().getOrDefault(c, Map.of()).getOrDefault(language, c))
			.collect(Collectors.joining(", ")) + ".";
	}

	private static Set<String> minus(Set<String> a, Set<String> b) {
		Set<String> out = new HashSet<>(a);
		out.removeAll(b);
		return out;
	}

	private static String date(Instant at, String language) {
		return at.atZone(ZONE)
			.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.forLanguageTag(language)));
	}

}
