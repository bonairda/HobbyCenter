package com.hobbycenter.shared.inbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Hilos de conversación de una persona para su bandeja única de mensajes (ADR-094): mensajes
 * directos (Messaging), compras del mercado (Marketplace) y reservas (Shops). Cada módulo da los
 * suyos con sus tablas; Messaging los junta y lleva hasta dónde ha leído cada hilo.
 */
public interface InboxSource {

	/** {@code DIRECT}, {@code MARKETPLACE} o {@code RESERVATION}. */
	String source();

	/** Hilos con algún mensaje, los más recientes primero (como mucho {@code limit}). */
	List<InboxThread> threads(UUID userId, int limit);

	/**
	 * @param id el hilo en su módulo (conversación, transacción o reserva)
	 * @param title con quién o sobre qué (el item, la tienda)
	 * @param otherUserId la otra persona (null si es una tienda)
	 * @param lastAuthorId quién escribió el último mensaje
	 * @param route pantalla del hilo
	 * @param icon icono de Material
	 */
	record InboxThread(String source, UUID id, String title, UUID otherUserId, String lastBody, UUID lastAuthorId,
			Instant lastAt, String route, String icon) {
	}

}
