package com.hobbycenter.messaging;

import java.util.Optional;
import java.util.UUID;

/** Mensajes directos para Moderation: ver uno reportado y retirarlo. */
public interface MessagingCatalog {

	/** @param path la conversación (solo la abren sus dos personas) */
	record MessageRef(UUID id, UUID authorId, UUID conversationId, String excerpt, String path) {
	}

	Optional<MessageRef> message(UUID id);

	/** ¿Forma {@code userId} parte de la conversación del mensaje? (solo ellas lo pueden reportar) */
	boolean participant(UUID messageId, UUID userId);

	/** Retira el mensaje (queda como eliminado en la conversación). */
	void remove(UUID id);

}
