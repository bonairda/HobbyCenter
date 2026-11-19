package com.hobbycenter.identity.application;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import com.hobbycenter.identity.config.IdentityProperties;
import com.hobbycenter.notification.EmailSender;
import com.hobbycenter.notification.EmailSender.EmailMessage;
import com.hobbycenter.shared.tx.AfterCommit;

/**
 * Emails de Identity en {@code es} / {@code en}. Se envían tras confirmar la
 * transacción para no mandar enlaces a tokens que no llegaron a guardarse.
 */
@Component
class IdentityMails {

	private final EmailSender sender;

	private final IdentityProperties props;

	IdentityMails(EmailSender sender, IdentityProperties props) {
		this.sender = sender;
		this.props = props;
	}

	void sendVerification(String to, String username, String language, String token) {
		String link = props.frontendUrl() + "/verify-email?token=" + encode(token);
		boolean en = "en".equals(language);
		String subject = en ? "Confirm your HobbyCenter account" : "Confirma tu cuenta de HobbyCenter";
		String intro = en ? "Hi %s, confirm your email to activate your account:"
				: "Hola %s, confirma tu email para activar tu cuenta:";
		String button = en ? "Confirm email" : "Confirmar email";
		String outro = en ? "The link expires in 24 hours. If you did not sign up, ignore this email."
				: "El enlace caduca en 24 horas. Si no te has registrado, ignora este email.";
		send(to, subject, intro.formatted(username), button, link, outro);
	}

	void sendPasswordReset(String to, String username, String language, String token) {
		String link = props.frontendUrl() + "/reset-password?token=" + encode(token);
		boolean en = "en".equals(language);
		String subject = en ? "Reset your HobbyCenter password" : "Restablece tu contraseña de HobbyCenter";
		String intro = en ? "Hi %s, use this link to choose a new password:"
				: "Hola %s, usa este enlace para elegir una contraseña nueva:";
		String button = en ? "Reset password" : "Restablecer contraseña";
		String outro = en ? "The link expires in 1 hour. If you did not request it, ignore this email."
				: "El enlace caduca en 1 hora. Si no lo has pedido, ignora este email.";
		send(to, subject, intro.formatted(username), button, link, outro);
	}

	private void send(String to, String subject, String intro, String button, String link, String outro) {
		String text = intro + "\n\n" + link + "\n\n" + outro + "\n\nHobbyCenter";
		String html = """
				<div style="font-family:Roboto,Arial,sans-serif;max-width:520px;margin:auto;color:#1b1b1f">
				  <h2 style="margin:0 0 16px">HobbyCenter</h2>
				  <p>%s</p>
				  <p style="margin:24px 0"><a href="%s" style="background:#005cbb;color:#fff;padding:12px 20px;border-radius:20px;text-decoration:none">%s</a></p>
				  <p style="color:#5f5e62;font-size:13px">%s</p>
				</div>
				""".formatted(HtmlUtils.htmlEscape(intro), HtmlUtils.htmlEscape(link), HtmlUtils.htmlEscape(button),
				HtmlUtils.htmlEscape(outro));
		AfterCommit.run(() -> sender.send(new EmailMessage(to, subject, text, html)));
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

}
