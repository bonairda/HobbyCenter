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

	NotificationMessages(NotificationProperties props) {
		this.props = props;
	}

	record Message(String title, String body, String url) {
	}

	private static final Map<String, String[]> TEXTS = Map.of(
			"NEW_FOLLOWER", new String[] { "%s empezó a seguirte", "%s started following you" },
			"FRIEND_REQUEST", new String[] { "%s quiere ser tu amigo", "%s wants to be your friend" },
			"FRIEND_ACCEPTED", new String[] { "%s aceptó tu solicitud de amistad", "%s accepted your friend request" },
			"ACTIVITY_COMMENT", new String[] { "%s comentó tu actividad", "%s commented on your activity" },
			"ACTIVITY_REACTION", new String[] { "%s reaccionó a tu actividad", "%s reacted to your activity" },
			"MENTION", new String[] { "%s te mencionó en un comentario", "%s mentioned you in a comment" },
			"PROPOSAL_PUBLISHED", new String[] { "Tu propuesta «%s» se ha publicado", "Your proposal \"%s\" was published" },
			"PROPOSAL_REJECTED", new String[] { "Tu propuesta «%s» se ha rechazado", "Your proposal \"%s\" was rejected" });

	/**
	 * @param actorName nombre visible del actor (null si no hay)
	 * @param actorUsername para enlazar a su perfil
	 */
	Message render(Notification n, String actorName, String actorUsername, String language) {
		boolean en = "en".equals(language);
		String[] pair = TEXTS.getOrDefault(n.type(), new String[] { "Tienes una notificación nueva", "You have a new notification" });
		String subject = n.type().startsWith("PROPOSAL_") ? String.valueOf(n.payload().getOrDefault("title", ""))
				: actorName != null ? actorName : en ? "Someone" : "Alguien";
		String title = (en ? pair[1] : pair[0]).formatted(subject);
		String body = n.payload().get("reason") instanceof String reason ? reason
				: en ? "Open HobbyCenter to see it." : "Abre HobbyCenter para verlo.";
		return new Message(title, body, props.frontendUrl() + path(n, actorUsername));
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

	String preferencesUrl() {
		return props.frontendUrl() + "/settings/notifications";
	}

}
