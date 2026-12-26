package com.hobbycenter.notification.internal;

import java.util.Map;

import org.springframework.stereotype.Component;

import com.hobbycenter.notification.internal.NotificationStore.Notification;

/**
 * Textos de las notificaciones para email y push en {@code es} / {@code en}, y el enlace
 * de destino en la web (los mismos destinos que la bandeja).
 */
@Component
class NotificationMessages {

	private final NotificationProperties props;

	private final TemplateStore templates;

	private final UnsubscribeTokens unsubscribe;

	NotificationMessages(NotificationProperties props, TemplateStore templates, UnsubscribeTokens unsubscribe) {
		this.props = props;
		this.templates = templates;
		this.unsubscribe = unsubscribe;
	}

	record Message(String title, String body, String url) {
	}

	/**
	 * Título y texto desde las plantillas editables ({@link TemplateStore}).
	 * @param actorName nombre visible del actor (null si no hay)
	 * @param actorUsername para enlazar a su perfil
	 */
	Message render(Notification n, String actorName, String actorUsername, String language) {
		boolean en = "en".equals(language);
		if ("ANNOUNCEMENT".equals(n.type())) {
			// Comunicación a un grupo (ADR-091): el texto va en el aviso, en los dos idiomas
			String title = n.payload().get("title") instanceof Map<?, ?> t ? localized(t, language) : "HobbyCenter";
			String body = n.payload().get("body") instanceof Map<?, ?> b ? localized(b, language) : "";
			return new Message(title, body, props.frontendUrl() + path(n, actorUsername));
		}
		Map<String, String> values = new java.util.HashMap<>();
		// Todo dato del aviso se puede usar en la plantilla con su nombre ({shop}, {list}, {borrower}…)
		n.payload().forEach((key, value) -> {
			if (value instanceof String || value instanceof Number) {
				values.put(key, String.valueOf(value));
			}
		});
		values.put("actor", actorName != null ? actorName : en ? "Someone" : "Alguien");
		values.put("title", String.valueOf(n.payload().getOrDefault("title", "")));
		values.put("reason", n.payload().get("reason") instanceof String r && !r.isBlank() ? r : "—");
		values.put("community", String.valueOf(n.payload().getOrDefault("communityName", "")));
		values.put("achievement",
				n.payload().get("achievement") instanceof Map<?, ?> name ? localized(name, language) : "");
		values.put("raffle", n.payload().get("raffle") instanceof Map<?, ?> raffle ? localized(raffle, language) : "");
		values.put("change", n.payload().get("change") instanceof Map<?, ?> change ? localized(change, language) : "");
		values.put("date", n.payload().get("date") instanceof String d ? date(d, language) : "");
		values.put("status", status(n, en));
		String url = props.frontendUrl() + path(n, actorUsername);
		return templates.find(n.type())
			.map(t -> new Message(t.title(language, values), t.body(language, values), url))
			.orElseGet(() -> new Message(en ? "You have a new notification" : "Tienes una notificación nueva",
					en ? "Open HobbyCenter to see it." : "Abre HobbyCenter para verlo.", url));
	}

	/** Qué ha pasado con el pedido, el acuerdo o el reporte, para que el asunto lo diga sin abrirlo. */
	private static String status(Notification n, boolean en) {
		String reason = n.payload().get("reason") instanceof String r && !r.isBlank() ? ": «" + r + "»" : "";
		return switch (String.valueOf(n.payload().getOrDefault("status", ""))) {
			case "PENDING" -> en ? "new reservation" : "reserva nueva";
			case "ORDER" -> en ? "new order" : "pedido nuevo";
			case "CONFIRMED" -> en ? "confirmed" : "confirmado";
			case "PAID" -> en ? "payment received" : "pago recibido";
			case "SHIPPED" -> en ? "on its way" : "enviado";
			case "TRADE_SENT" -> en ? "the other part of the trade is on its way" : "la otra parte del intercambio va de camino";
			case "TRACKING" -> en ? "it now has a tracking number" : "ya tiene número de seguimiento";
			case "COMPLETED" -> en ? "completed" : "completado";
			case "CANCELLED" -> (en ? "cancelled" : "cancelado") + reason;
			case "EXPIRED" -> en ? "expired" : "caducado";
			case "DISPUTED" -> en ? "a problem was reported" : "se ha avisado de un problema";
			case "RESOLVED" -> en ? "we took action" : "hemos tomado medidas";
			case "REVIEWING" -> en ? "under review" : "en revisión";
			case "PLANNED" -> en ? "planned" : "planificada";
			case "IN_PROGRESS" -> en ? "in progress" : "en marcha";
			case "WAITING" -> en ? "waiting for your reply" : "esperando tu respuesta";
			case "DONE" -> en ? "solved and closed" : "resuelta y cerrada";
			case "DECLINED" -> en ? "closed, we won't do it" : "cerrada, no se hará";
			case "DISMISSED" -> en ? "we found nothing against the rules" : "no hemos visto nada contra las normas";
			default -> en ? "there is news" : "hay novedades";
		};
	}

	/** Fecha ISO ({@code yyyy-MM-dd}) en el formato del idioma. */
	private static String date(String iso, String language) {
		try {
			java.time.LocalDate d = java.time.LocalDate.parse(iso);
			return d.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.LONG)
				.withLocale(java.util.Locale.forLanguageTag("en".equals(language) ? "en" : "es")));
		}
		catch (java.time.format.DateTimeParseException ex) {
			return iso;
		}
	}

	/** Texto de un mapa {@code {"es", "en"}} en el idioma pedido (o en español). */
	private static String localized(Map<?, ?> texts, String language) {
		Object v = texts.get(language);
		if (v == null) {
			v = texts.get("es");
		}
		return v == null ? "" : String.valueOf(v);
	}

	/** Asunto y entrada del resumen por email. */
	Message digest(int count, String language) {
		Map<String, String> values = Map.of("count", String.valueOf(count));
		String inbox = props.frontendUrl() + "/notifications";
		return templates.find(TemplateStore.DIGEST)
			.map(t -> new Message(t.title(language, values), t.body(language, values), inbox))
			.orElseGet(() -> new Message("HobbyCenter: " + count, "", inbox));
	}

	/** Enlace de la web para darse de baja de un email ({@code scope}: tipo o DIGEST). */
	String unsubscribePageUrl(java.util.UUID userId, String scope) {
		return props.frontendUrl() + "/unsubscribe?token=" + unsubscribe.create(userId, scope);
	}

	/** URL de la API para la baja en un clic del cliente de correo (RFC 8058). */
	String unsubscribeApiUrl(java.util.UUID userId, String scope) {
		return props.frontendUrl() + "/api/v1/notifications/unsubscribe?token=" + unsubscribe.create(userId, scope);
	}

	/** Cabeceras de baja en un clic. */
	Map<String, String> unsubscribeHeaders(java.util.UUID userId, String scope) {
		return Map.of("List-Unsubscribe", "<" + unsubscribeApiUrl(userId, scope) + ">", "List-Unsubscribe-Post",
				"List-Unsubscribe=One-Click");
	}

	/** Ruta en la web, igual que los enlaces de la bandeja. */
	static String path(Notification n, String actorUsername) {
		Map<String, Object> p = n.payload();
		return switch (n.type()) {
			case "FRIEND_REQUEST" -> "/friends";
			case "ACTIVITY_COMMENT", "ACTIVITY_REACTION", "MENTION" -> "/activity/" + p.get("activityId");
			case "PROPOSAL_PUBLISHED" -> p.get("hobby") != null ? "/h/" + p.get("hobby") + "/items/" + p.get("itemId")
					: "/proposals";
			case "PROPOSAL_REJECTED" -> "/proposals";
			case "MODERATION_WARNING", "ACCOUNT_SUSPENDED" -> "/legal/terms";
			case "ACCOUNT_VIEWED_BY_SUPPORT" -> "/notifications";
			case "ANNOUNCEMENT" -> p.get("link") instanceof String l && l.startsWith("/") ? l : "/notifications";
			case "REVIEW_REPLY" -> p.get("hobby") != null
					? "/h/" + p.get("hobby") + "/items/" + p.get("itemId") + "#review-" + p.get("reviewId") : "/notifications";
			case "COMMUNITY_REPLY", "COMMUNITY_MENTION" -> "/c/" + p.get("communitySlug") + "/t/" + p.get("topicId")
					+ (p.get("postId") != null ? "#post-" + p.get("postId") : "");
			case "COMMUNITY_JOIN_REQUEST" -> "/c/" + p.get("communitySlug") + "/members";
			case "COMMUNITY_JOIN_APPROVED" -> "/c/" + p.get("communitySlug");
			case "MARKETPLACE_OFFER", "MARKETPLACE_OFFER_REJECTED", "MARKETPLACE_OFFER_CLOSED" -> "/marketplace/" + p.get("listingId");
			case "MARKETPLACE_OFFER_ACCEPTED", "MARKETPLACE_TRANSACTION", "MARKETPLACE_MESSAGE" ->
				"/marketplace/transactions/" + p.get("transactionId");
			case "PREMIUM_STARTED", "PREMIUM_TRIAL_ENDING", "PREMIUM_PAYMENT_FAILED", "PREMIUM_ENDED" ->
				"/settings/subscription";
			case "GOAL_REACHED" -> "/goals";
			case "RAFFLE_WON", "RAFFLE_INVITED" -> "/raffles";
			case "LOAN_DUE" -> "/loans";
			case "LOAN_RECEIVED" -> "/loans?tab=borrowed";
			case "SHOP_INVITATION" -> "/shops";
			case "REPORT_CLOSED" -> "/notifications";
			case "STAFF_REVIEW" -> p.get("route") instanceof String r && r.startsWith("/admin") ? r : "/admin";
			case "SET_COMPLETED" -> p.get("hobby") != null ? "/h/" + p.get("hobby") + "/lists/" + p.get("setKey")
					: "/notifications";
			case "ACCOUNT_CHANGED", "CALENDAR_NOTE", "SET_ITEM_AVAILABLE", "LIST_SHARED", "DONATION_OFFERED", "DONATION_RECEIVED", "DONATION_CANCELLED" -> p.get("route") instanceof String r && r.startsWith("/") ? r : "/notifications";
			case "SUPPORT_NEW", "SUPPORT_CLOSED" -> "/admin/support/" + p.get("ticketId");
			case "SUPPORT_REPLY", "SUPPORT_STATUS" -> "/support/" + p.get("ticketId");
			case "ACHIEVEMENT_UNLOCKED" -> p.get("username") instanceof String u && !u.isBlank() ? "/u/" + u + "/stats"
					: "/notifications";
			default -> actorUsername != null ? "/u/" + actorUsername : "/notifications";
		};
	}

	/** Email HTML sencillo con botón y enlace a las preferencias. */
	String html(String heading, String intro, String button, String link, String footer) {
		return """
				<div style="font-family:Roboto,Arial,sans-serif;max-width:520px;margin:auto;color:#1b1b1f">
				  <h2 style="margin:0 0 16px">HobbyCenter</h2>
				  <p style="font-size:16px"><strong>%s</strong></p>
				  %s
				  <p style="margin:24px 0"><a href="%s" style="background:#005cbb;color:#fff;padding:12px 20px;border-radius:20px;text-decoration:none">%s</a></p>
				  <p style="color:#5e5e62;font-size:12px">%s</p>
				</div>
				""".formatted(Html.escape(heading), intro, Html.escape(link), Html.escape(button),
				footer);
	}

	/** URL pública de una ruta de la app (p. ej. las novedades del resumen). */
	String url(String path) {
		return props.frontendUrl() + path;
	}

	String preferencesUrl() {
		return props.frontendUrl() + "/settings/notifications";
	}

}
