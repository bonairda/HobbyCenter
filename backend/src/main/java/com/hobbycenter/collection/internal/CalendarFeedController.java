package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.media.Schema;

/** Enlace privado con el calendario de una persona, para el de su móvil (ADR-340). */
@RestController
@RequestMapping("/api/v1")
class CalendarFeedController {

	private static final int READS_PER_HOUR = 120;

	private final CalendarFeedService feeds;

	private final RateLimiter limiter;

	CalendarFeedController(CalendarFeedService feeds, RateLimiter limiter) {
		this.feeds = feeds;
		this.limiter = limiter;
	}

	record CalendarFeedView(@Schema(requiredMode = REQUIRED) boolean active, Instant createdAt, Instant readAt) {
	}

	/** @param path ruta del enlace en esta misma web; no se vuelve a enseñar */
	record CalendarFeedLinkView(@Schema(requiredMode = REQUIRED) String path) {
	}

	@GetMapping("/me/calendar-feed")
	CalendarFeedView getMyCalendarFeed() {
		return feeds.of(CurrentUser.id())
			.map(f -> new CalendarFeedView(true, f.createdAt(), f.readAt()))
			.orElse(new CalendarFeedView(false, null, null));
	}

	/** Crea el enlace; el anterior deja de funcionar. */
	@PostMapping("/me/calendar-feed")
	CalendarFeedLinkView createMyCalendarFeed() {
		return new CalendarFeedLinkView(
				"/api/v1/calendar/" + feeds.create(CurrentUser.id(), LocaleContextHolder.getLocale()) + ".ics");
	}

	@DeleteMapping("/me/calendar-feed")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteMyCalendarFeed() {
		feeds.delete(CurrentUser.id());
	}

	/** Lo lee el calendario, sin sesión: el enlace es la llave. */
	@Hidden
	@GetMapping("/calendar/{token:[A-Za-z0-9_-]{43}}.ics")
	ResponseEntity<byte[]> readCalendarFeed(@PathVariable String token) {
		if (!limiter.tryAcquire("calendar-feed|" + token.substring(0, 12), READS_PER_HOUR, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many reads");
		}
		return feeds.read(token)
			.map(ics -> ResponseEntity.ok()
				.contentType(new MediaType("text", "calendar", StandardCharsets.UTF_8))
				.header("X-Robots-Tag", "noindex")
				.body(ics.getBytes(StandardCharsets.UTF_8)))
			.orElseThrow(() -> ApiException.notFound("Calendar"));
	}

}
