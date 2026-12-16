package com.hobbycenter.support;

import java.util.Set;
import java.util.UUID;

/** Eventos de Support (los usa Notification). Sin el nombre de quien atiende: responde «el equipo». */
public final class SupportEvents {

	private SupportEvents() {
	}

	/**
	 * Algo nuevo para el equipo: una solicitud o una respuesta de la persona.
	 * @param staffIds quien puede atenderla (sin su autor)
	 */
	public record SupportNeedsAttention(Set<UUID> staffIds, UUID ticketId, String title, boolean reply) {
	}

	/** El equipo ha respondido a la persona. */
	public record SupportReplied(UUID recipientId, UUID ticketId, String title) {
	}

	/** Cambio de estado: para su autor y, si se hizo realidad, para quien votó la idea. */
	public record SupportStatusChanged(Set<UUID> recipientIds, UUID ticketId, String title, String status) {
	}

}
