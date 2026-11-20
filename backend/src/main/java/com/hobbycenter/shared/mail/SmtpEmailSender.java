package com.hobbycenter.shared.mail;

import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

@Component
class SmtpEmailSender implements EmailSender {

	private static final Logger log = LoggerFactory.getLogger(SmtpEmailSender.class);

	private final JavaMailSender mailSender;

	private final String from;

	SmtpEmailSender(JavaMailSender mailSender, @Value("${hobbycenter.mail.from}") String from) {
		this.mailSender = mailSender;
		this.from = from;
	}

	@Override
	public void send(EmailMessage message) {
		try {
			deliver(message);
		}
		catch (IllegalStateException ex) {
			// No se propaga: el usuario puede pedir el reenvío. Se registra para diagnóstico.
			log.error("Error sending email '{}'", message.subject(), ex.getCause());
		}
	}

	@Override
	public void deliver(EmailMessage message) {
		try {
			MimeMessage mime = mailSender.createMimeMessage();
			MimeMessageHelper helper = new MimeMessageHelper(mime, true, StandardCharsets.UTF_8.name());
			helper.setFrom(from);
			helper.setTo(message.to());
			helper.setSubject(message.subject());
			helper.setText(message.textBody(), message.htmlBody());
			if (message.headers() != null) {
				for (var header : message.headers().entrySet()) {
					mime.setHeader(header.getKey(), header.getValue());
				}
			}
			mailSender.send(mime);
		}
		catch (MessagingException | MailException ex) {
			throw new IllegalStateException("Email delivery failed: " + ex.getMessage(), ex);
		}
	}

}
