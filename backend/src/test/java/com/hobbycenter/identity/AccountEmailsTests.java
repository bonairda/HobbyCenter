package com.hobbycenter.identity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.shared.mail.EmailSender.EmailMessage;

/** Textos editables de los emails de cuenta: se listan, se validan y se usan al enviar. */
@IntegrationTest
class AccountEmailsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void editedTextsAreUsedInVerificationEmails() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		assertThat(send(ana, "GET", "/api/v1/admin/account-emails", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "GET", "/api/v1/admin/account-emails", null)).bodyJson()
			.extractingPath("$[*].code")
			.asArray()
			.containsExactly("NEW_SIGN_IN", "PASSWORD_RESET", "VERIFY_EMAIL");
		assertThat(send(admin, "PUT", "/api/v1/admin/account-emails/VERIFY_EMAIL",
				"{\"subject\":{\"en\":\"Only English\"},\"intro\":{\"es\":\"x\"},\"button\":{\"es\":\"x\"},\"outro\":{\"es\":\"x\"}}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		var original = jdbc.sql("SELECT subject_i18n::text, intro_i18n::text, button_i18n::text, outro_i18n::text FROM account_email_templates WHERE code = 'VERIFY_EMAIL'")
			.query((rs, n) -> new String[] { rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4) })
			.single();
		try {
			assertThat(send(admin, "PUT", "/api/v1/admin/account-emails/VERIFY_EMAIL", """
					{"subject": {"es": "¡Bienvenido, {username}!", "en": "Welcome, {username}!"},
					 "intro": {"es": "Hola {username}, falta un paso:", "en": "Hi {username}, one step left:"},
					 "button": {"es": "Activar", "en": "Activate"},
					 "outro": {"es": "Caduca en 24 horas.", "en": "Expires in 24 hours."}}
					""")).hasStatusOk();
			String username = AuthTestSupport.uniqueUsername();
			String email = username + "@example.com";
			assertThat(auth.register(username, email)).hasStatus(HttpStatus.CREATED);
			EmailMessage sent = mail.sent().stream().filter(m -> m.to().equals(email)).reduce((a, b) -> b).orElseThrow();
			assertThat(sent.subject()).isEqualTo("¡Bienvenido, " + username + "!");
			assertThat(sent.textBody()).startsWith("Hola " + username + ", falta un paso:").contains("/verify-email?token=");
			assertThat(sent.htmlBody()).contains("Activar");
		}
		finally {
			// Los textos están cacheados: se restauran por la API para limpiar también la caché
			send(admin, "PUT", "/api/v1/admin/account-emails/VERIFY_EMAIL",
					"{\"subject\":%s,\"intro\":%s,\"button\":%s,\"outro\":%s}".formatted((Object[]) original));
		}
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "PUT" -> mvc.put().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
