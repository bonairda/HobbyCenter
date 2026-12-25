package com.hobbycenter.identity.application;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import com.hobbycenter.identity.application.AccountEmailTemplates.Template;
import com.hobbycenter.identity.config.IdentityProperties;
import com.hobbycenter.shared.mail.EmailSender;
import com.hobbycenter.shared.mail.EmailSender.EmailMessage;
import com.hobbycenter.shared.tx.AfterCommit;

/**
 * Emails de Identity en {@code es} / {@code en} con los textos editables de
 * {@link AccountEmailTemplates}. Se envían tras confirmar la transacción para no mandar
 * enlaces a tokens que no llegaron a guardarse.
 */
@Component
class IdentityMails {

	private final EmailSender sender;

	private final IdentityProperties props;

	private final AccountEmailTemplates templates;

	IdentityMails(EmailSender sender, IdentityProperties props, AccountEmailTemplates templates) {
		this.sender = sender;
		this.props = props;
		this.templates = templates;
	}

	/** @param returnUrl ruta de la app que quería ver al registrarse o entrar (ADR-315) */
	void sendVerification(String to, String username, String language, String token, String returnUrl) {
		send(AccountEmailTemplates.VERIFY_EMAIL, to, username, language, link("/verify-email", token, returnUrl));
	}

	void sendPasswordReset(String to, String username, String language, String token, String returnUrl) {
		send(AccountEmailTemplates.PASSWORD_RESET, to, username, language, link("/reset-password", token, returnUrl));
	}

	/** Solo se acepta volver a una ruta nuestra. */
	private String link(String path, String token, String returnUrl) {
		String back = GoogleOAuthService.safeReturnUrl(returnUrl);
		return props.frontendUrl() + path + "?token=" + encode(token)
				+ (back.equals("/") ? "" : "&returnUrl=" + encode(back));
	}

	void sendNewSignIn(String to, String username, String language, String device) {
		send(AccountEmailTemplates.NEW_SIGN_IN, to, username, language, props.frontendUrl() + "/settings/security",
				device);
	}

	private void send(String code, String to, String username, String language, String link) {
		send(code, to, username, language, link, "");
	}

	private void send(String code, String to, String username, String language, String link, String device) {
		Template t = templates.find(code).orElseThrow(() -> new IllegalStateException("Missing email template " + code));
		String subject = t.subject(language, username);
		String intro = t.intro(language, username).replace("{device}", device);
		String button = t.button(language);
		String outro = t.outro(language, username);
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
