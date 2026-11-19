package com.hobbycenter.content;

import java.util.UUID;

/**
 * Eventos de dominio de Content. {@code actorId} es quien hizo la acción;
 * {@code authorId} quien creó o propuso el item.
 */
public final class ContentEvents {

	private ContentEvents() {
	}

	/** Un item pasa a PUBLISHED (creado por admin o propuesta aprobada). */
	public record ItemPublished(UUID itemId, UUID hobbyId, UUID contentTypeId, UUID authorId, UUID actorId) {
	}

	public record ItemProposed(UUID itemId, UUID hobbyId, UUID contentTypeId, UUID authorId) {
	}

	public record ItemRejected(UUID itemId, UUID authorId, String reason, UUID actorId) {
	}

	public record ItemUpdated(UUID itemId, UUID actorId) {
	}

	/** El item duplicado apunta al canónico; Collection moverá sus relaciones (Fase 5). */
	public record ItemMerged(UUID itemId, UUID targetItemId, UUID actorId) {
	}

	public record ItemDeleted(UUID itemId, UUID actorId) {
	}

}
