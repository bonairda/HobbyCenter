package com.hobbycenter.moderation;

import java.util.UUID;

/** Eventos de Moderation (Notification los convierte en avisos). */
public final class ModerationEvents {

	private ModerationEvents() {
	}

	/** Alguien reporta algo: hay trabajo para moderación. */
	public record ReportCreated(UUID reportId, UUID reporterId, String targetType) {
	}

	/** Se ha revisado un reporte: se le dice a quien lo mandó. */
	public record ReportClosed(UUID reportId, UUID reporterId, String targetType, boolean resolved) {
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
