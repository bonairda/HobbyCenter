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

	record EmailMessage(String to, String subject, String textBody, String htmlBody) {
	}

}
