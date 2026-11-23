package com.hobbycenter.moderation;

import java.util.UUID;

/** Eventos de Moderation (Notification los convierte en avisos). */
public final class ModerationEvents {

	private ModerationEvents() {
	}

	/**
	 * Moderación avisa al autor de un contenido reportado (y quizá lo suspende).
	 * @param targetType tipo del contenido (ITEM, POST, REVIEW…)
	 * @param reason nota de la resolución, si la hay
	 * @param suspended si además se suspendió la cuenta
	 */
	public record UserWarned(UUID userId, UUID moderatorId, String targetType, String reason, boolean suspended) {
	}

}
