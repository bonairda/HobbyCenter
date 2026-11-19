package com.hobbycenter;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.hobbycenter.notification.EmailSender;

/** Sustituye el envío SMTP por un buzón en memoria para los tests. */
@TestConfiguration(proxyBeanMethods = false)
public class TestMailConfiguration {

	@Bean
	@Primary
	RecordingEmailSender recordingEmailSender() {
		return new RecordingEmailSender();
	}

	public static class RecordingEmailSender implements EmailSender {

		private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

		private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();

		@Override
		public void send(EmailMessage message) {
			sent.add(message);
		}

		public List<EmailMessage> sent() {
			return sent;
		}

		/** Token del último email enviado a {@code to} cuyo enlace contiene {@code pathPart}. */
		public Optional<String> lastToken(String to, String pathPart) {
			for (int i = sent.size() - 1; i >= 0; i--) {
				EmailMessage m = sent.get(i);
				if (m.to().equals(to) && m.textBody().contains(pathPart)) {
					Matcher matcher = TOKEN.matcher(m.textBody());
					if (matcher.find()) {
						return Optional.of(matcher.group(1));
					}
				}
			}
			return Optional.empty();
		}

	}

}
