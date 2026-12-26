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
	ACHIEVEMENT_UNLOCKED(false, true),
	// Fase 14 · Premium (lo que afecta a lo que paga el usuario va también por email)
	PREMIUM_STARTED(true, true), PREMIUM_TRIAL_ENDING(true, true), PREMIUM_PAYMENT_FAILED(true, true),
	PREMIUM_ENDED(true, true),
	// Fase 15 · Marketplace (lo que pide una respuesta va también por email)
	MARKETPLACE_OFFER(true, true), MARKETPLACE_OFFER_ACCEPTED(true, true), MARKETPLACE_OFFER_REJECTED(false, true),
	MARKETPLACE_OFFER_CLOSED(false, true),
	MARKETPLACE_TRANSACTION(true, true), MARKETPLACE_MESSAGE(false, true),
	// Moderación: avisos obligatorios (no aparecen en las preferencias ni se pueden desactivar)
	MODERATION_WARNING(true, true, true), ACCOUNT_SUSPENDED(true, false, true),
	// Fase 23: el equipo vio la cuenta como la persona (soporte, solo lectura)
	ACCOUNT_VIEWED_BY_SUPPORT(true, false, true),
	// Fase 23: novedades y anuncios del equipo (el email solo con consentimiento)
	ANNOUNCEMENT(false, true),
	// Reseñas: respuestas
	REVIEW_REPLY(false, true),
	// Fase 19 · Tiendas: reservas (piden respuesta) y sus mensajes
	SHOP_RESERVATION(true, true), SHOP_MESSAGE(false, true), SHOP_EVENT_CANCELLED(true, true),
	// Fase 24 · Mensajes directos (un aviso por tanda de mensajes sin leer)
	DIRECT_MESSAGE(false, true),
	// Fase 24 · Alertas de la lista de deseos (como mucho una al día por item y tipo)
	WISHLIST_AVAILABLE(true, true),
	// Fase 26 · Retos anuales cumplidos
	GOAL_REACHED(false, true),
	// Fase 26 · Plazo de un préstamo (lo pide la persona al prestar)
	LOAN_DUE(true, true), CALENDAR_NOTE(false, true),
	// Fase 27 · Sets: completado y algo que falta a la venta (ADR-116)
	SET_COMPLETED(false, true),
	SET_ITEM_AVAILABLE(true, true),
	// Alguien comparte una lista contigo (ADR-141)
	LIST_SHARED(false, true),
	// Donaciones a una lista (ADR-168): ofrecida, recibida y cancelada (hay que decir si aún se tiene)
	DONATION_OFFERED(true, true), DONATION_RECEIVED(false, true), DONATION_CANCELLED(true, true),
	// Ayuda y sugerencias (ADR-122): lo nuevo, para el equipo; respuestas y estado, para quien escribió
	SUPPORT_NEW(false, true), SUPPORT_CLOSED(false, true), SUPPORT_REPLY(true, true), SUPPORT_STATUS(false, true),
	// ADR-193: te apuntan un préstamo, te invitan al equipo de una tienda, se cierra lo que reportaste
	LOAN_RECEIVED(false, true), SHOP_INVITATION(true, true), REPORT_CLOSED(false, true),
	// Para el equipo: un reporte, una propuesta o una tienda por revisar (uno por tipo sin leer)
	STAFF_REVIEW(false, true),
	// Te ha tocado un sorteo (ADR-323)
	RAFFLE_WON(true, true, true),
	/** Le han elegido para un sorteo (ADR-327). */
	RAFFLE_INVITED(true, false, true),
	// ADR-266: el equipo te da o te cambia algo (plan, permisos, funciones, seguridad, tu tienda)
	ACCOUNT_CHANGED(true, true, true);

	final boolean emailDefault;

	final boolean pushDefault;

	/** Avisos que el usuario no puede desactivar (moderación de su cuenta). */
	final boolean mandatory;

	NotificationType(boolean emailDefault, boolean pushDefault) {
		this(emailDefault, pushDefault, false);
	}

	NotificationType(boolean emailDefault, boolean pushDefault, boolean mandatory) {
		this.mandatory = mandatory;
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
