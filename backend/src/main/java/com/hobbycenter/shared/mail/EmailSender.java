package com.hobbycenter.shared.mail;

/**
 * Envío de emails transaccionales. Implementación SMTP: Mailpit en local, Resend
 * (vía SMTP) en staging/prod (ADR-013).
 */
public interface EmailSender {

	/** Envía; si falla, lo registra y no lanza (emails que el usuario puede volver a pedir). */
	void send(EmailMessage message);

	/** Envía y lanza {@link IllegalStateException} si falla (entregas con reintentos). */
	default void deliver(EmailMessage message) {
		send(message);
	}

	/** @param headers cabeceras adicionales (p.ej. List-Unsubscribe) */
	record EmailMessage(String to, String subject, String textBody, String htmlBody,
			java.util.Map<String, String> headers) {

		public EmailMessage(String to, String subject, String textBody, String htmlBody) {
			this(to, subject, textBody, htmlBody, java.util.Map.of());
		}

	}

}
