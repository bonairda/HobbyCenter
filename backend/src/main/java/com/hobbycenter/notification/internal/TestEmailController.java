package com.hobbycenter.notification.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Duration;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.identity.UserContacts;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.mail.EmailSender;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Puesta en marcha (ADR-110/112): manda un correo de prueba a la propia cuenta para comprobar que el
 * servidor de correo entrega de verdad, no solo que está configurado. Si falla, devuelve el motivo.
 */
@RestController
@RequestMapping("/api/v1/admin/setup")
class TestEmailController {

	/** Envíos por persona y hora: es una comprobación, no un canal para mandar correo. */
	private static final int PER_HOUR = 5;

	private final EmailSender mail;

	private final UserContacts contacts;

	private final RateLimiter limiter;

	TestEmailController(EmailSender mail, UserContacts contacts, RateLimiter limiter) {
		this.mail = mail;
		this.contacts = contacts;
		this.limiter = limiter;
	}

	record TestEmailResult(@Schema(requiredMode = REQUIRED) String to, @Schema(requiredMode = REQUIRED) boolean sent,
			String error) {
	}

	@PostMapping("/test-email")
	@PreAuthorize("hasAuthority('config.read')")
	TestEmailResult sendTestEmail() {
		UUID userId = CurrentUser.id();
		UserContacts.Contact contact = contacts.accountContact(userId)
			.orElseThrow(() -> ApiException.notFound("Account"));
		if (!limiter.tryAcquire("test-email:" + userId, PER_HOUR, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many test emails, try later");
		}
		boolean es = !"en".equals(contact.language());
		String subject = es ? "HobbyCenter: correo de prueba" : "HobbyCenter: test email";
		String text = es ? "Si lees esto, el correo de HobbyCenter funciona. No hace falta responder."
				: "If you can read this, HobbyCenter email works. No need to reply.";
		try {
			mail.deliver(new EmailSender.EmailMessage(contact.email(), subject, text, "<p>" + text + "</p>"));
			return new TestEmailResult(contact.email(), true, null);
		}
		catch (IllegalStateException ex) {
			// El motivo ayuda a arreglar la configuración (host, credenciales, remitente no verificado…)
			return new TestEmailResult(contact.email(), false, ex.getMessage());
		}
	}

}
