package com.hobbycenter.support;

import java.util.Set;
import java.util.UUID;

/** Eventos de Support (los usa Notification). Sin el nombre de quien atiende: responde «el equipo». */
public final class SupportEvents {

	private SupportEvents() {
	}

	/**
	 * Algo nuevo para el equipo: una solicitud, una respuesta de la persona o que la da por solucionada.
	 * @param staffIds quien puede atenderla (sin su autor)
	 * @param repeated ya la tenía pendiente: solo se mueve la burbuja de mensajes, sin otro aviso
	 */
	public record SupportNeedsAttention(Set<UUID> staffIds, UUID ticketId, String title, StaffNews news,
			boolean repeated) {
	}

	public enum StaffNews {

		OPENED, REPLIED, CLOSED

	}

	/** El equipo ha respondido a la persona. */
	public record SupportReplied(UUID recipientId, UUID ticketId, String title) {
	}

	/** Cambio de estado: para su autor y, si se hizo realidad, para quien votó la idea. */
	public record SupportStatusChanged(Set<UUID> recipientIds, UUID ticketId, String title, String status) {
	}

}
