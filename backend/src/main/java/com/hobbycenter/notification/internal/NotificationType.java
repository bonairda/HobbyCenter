package com.hobbycenter.notification.internal;

/**
 * Tipos de notificación (el usuario puede desactivar cada uno por canal). Los valores
 * indican si el canal está activado por defecto: la bandeja siempre; el email solo para
 * lo que pide una acción o una respuesta; el push para casi todo (la suscripción del
 * navegador ya es una aceptación explícita).
 */
enum NotificationType {

	NEW_FOLLOWER(false, true), FRIEND_REQUEST(true, true), FRIEND_ACCEPTED(false, true),
	ACTIVITY_COMMENT(false, true), ACTIVITY_REACTION(false, false), MENTION(true, true),
	PROPOSAL_PUBLISHED(true, true), PROPOSAL_REJECTED(true, true),
	// Fase 10 · Comunidad
	COMMUNITY_REPLY(false, true), COMMUNITY_MENTION(true, true), COMMUNITY_JOIN_REQUEST(true, true),
	COMMUNITY_JOIN_APPROVED(true, true),
	// Fase 12 · Logros
	ACHIEVEMENT_UNLOCKED(false, true);

	final boolean emailDefault;

	final boolean pushDefault;

	NotificationType(boolean emailDefault, boolean pushDefault) {
		this.emailDefault = emailDefault;
		this.pushDefault = pushDefault;
	}

	boolean defaultFor(String channel) {
		return switch (channel) {
			case NotificationStore.EMAIL -> emailDefault;
			case NotificationStore.WEB_PUSH -> pushDefault;
			default -> true;
		};
	}

}
