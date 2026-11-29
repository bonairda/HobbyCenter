package com.hobbycenter.messaging;

import java.util.UUID;

/** Eventos de Messaging. */
public final class MessagingEvents {

	private MessagingEvents() {
	}

	/** Mensaje directo nuevo para {@code recipientId} (aviso solo si tenía el hilo leído). */
	public record DirectMessageSent(UUID recipientId, UUID actorId, UUID conversationId, UUID messageId) {
	}

}
