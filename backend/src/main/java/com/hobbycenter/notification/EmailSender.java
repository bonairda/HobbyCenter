package com.hobbycenter.notification;

/**
 * Envío de emails transaccionales. Implementación SMTP: Mailpit en local, Resend
 * (vía SMTP) en staging/prod (ADR-013).
 */
public interface EmailSender {

	void send(EmailMessage message);

	record EmailMessage(String to, String subject, String textBody, String htmlBody) {
	}

}
