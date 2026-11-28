package com.hobbycenter.notification.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.digest.DigestSource.DigestSection;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Vista previa del próximo resumen por email (ADR-083). */
@RestController
@RequestMapping("/api/v1/me/digest")
class DigestController {

	private final DigestJob digests;

	private final NotificationStore store;

	private final Clock clock;

	DigestController(DigestJob digests, NotificationStore store, Clock clock) {
		this.digests = digests;
		this.store = store;
		this.clock = clock;
	}

	/**
	 * @param since desde cuándo cuenta (el último resumen o, si no hay, el periodo elegido; una
	 * semana sin resumen activo)
	 * @param unreadCount avisos sin leer que incluiría
	 */
	record DigestPreviewView(@Schema(requiredMode = REQUIRED) String digest,
			@Schema(requiredMode = REQUIRED) Instant since, @Schema(requiredMode = REQUIRED) int unreadCount,
			@Schema(requiredMode = REQUIRED) List<DigestSection> sections) {
	}

	@GetMapping("/preview")
	DigestPreviewView previewMyDigest() {
		UUID user = CurrentUser.id();
		String digest = store.digest(user);
		Duration period = "DAILY".equals(digest) ? Duration.ofDays(1) : Duration.ofDays(7);
		Instant since = digests.since(user, period, clock.instant());
		String language = "en".equals(LocaleContextHolder.getLocale().getLanguage()) ? "en" : "es";
		DigestJob.Content content = digests.content(user, since, language);
		return new DigestPreviewView(digest, since, content.unread().size(), content.sections());
	}

}
