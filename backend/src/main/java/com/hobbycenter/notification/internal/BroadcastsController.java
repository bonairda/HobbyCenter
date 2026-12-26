package com.hobbycenter.notification.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.audience.Audience;
import com.hobbycenter.shared.audience.AudienceSegments.SegmentInfo;

import io.swagger.v3.oas.annotations.media.Schema;

/** Comunicaciones a grupos de personas (ADR-091), con el permiso notification.broadcast. */
@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasAuthority('notification.broadcast')")
class BroadcastsController {

	private final BroadcastService broadcasts;

	private final Audience audience;

	BroadcastsController(BroadcastService broadcasts, Audience audience) {
		this.broadcasts = broadcasts;
		this.audience = audience;
	}

	record BroadcastSegment(@Schema(requiredMode = REQUIRED) String key, String param) {
	}

	record BroadcastRequest(Map<String, String> title, Map<String, String> body, String link, Set<String> channels,
			List<BroadcastSegment> segments) {
	}

	record BroadcastView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) Map<String, String> title,
			@Schema(requiredMode = REQUIRED) Map<String, String> body, String link,
			@Schema(requiredMode = REQUIRED) Set<String> channels, @Schema(requiredMode = REQUIRED) List<BroadcastSegment> segments,
			@Schema(requiredMode = REQUIRED) String status, Instant scheduledAt, Instant sentAt, Integer recipients,
			@Schema(requiredMode = REQUIRED) Instant createdAt, @Schema(requiredMode = REQUIRED) long delivered,
			@Schema(requiredMode = REQUIRED) long failed, @Schema(requiredMode = REQUIRED) long pending) {
	}

	record BroadcastAudienceView(@Schema(requiredMode = REQUIRED) long recipients,
			@Schema(requiredMode = REQUIRED) long email) {
	}

	record BroadcastScheduleRequest(Instant scheduledAt) {
	}

	private BroadcastView view(BroadcastService.Broadcast b) {
		BroadcastService.Stats s = broadcasts.stats(b.id());
		return new BroadcastView(b.id(), b.title(), b.body(), b.link(), b.channels(),
				b.segments().stream().map(x -> new BroadcastSegment(x.key(), x.param())).toList(), b.status(),
				b.scheduledAt(), b.sentAt(), b.recipients(), b.createdAt(), s.delivered(), s.failed(), s.pending());
	}

	private static List<Audience.Segment> segments(List<BroadcastSegment> list) {
		return list == null ? List.of() : list.stream().map(s -> new Audience.Segment(s.key(), s.param())).toList();
	}

	@GetMapping("/audience-segments")
	List<SegmentInfo> listAudienceSegments() {
		return audience.segments();
	}

	@PostMapping("/audience-segments/count")
	BroadcastAudienceView countAudience(@RequestBody List<BroadcastSegment> segments) {
		Map<String, Long> n = broadcasts.audienceOf(segments(segments));
		return new BroadcastAudienceView(n.get("recipients"), n.get("email"));
	}

	@GetMapping("/broadcasts")
	List<BroadcastView> listBroadcasts() {
		return broadcasts.list().stream().map(this::view).toList();
	}

	@PostMapping("/broadcasts")
	@ResponseStatus(HttpStatus.CREATED)
	BroadcastView createBroadcast(@RequestBody BroadcastRequest r) {
		UUID id = broadcasts.save(null, r.title(), r.body(), r.link(), r.channels(), segments(r.segments()));
		return view(broadcasts.get(id));
	}

	@PutMapping("/broadcasts/{id}")
	BroadcastView updateBroadcast(@PathVariable UUID id, @RequestBody BroadcastRequest r) {
		broadcasts.save(id, r.title(), r.body(), r.link(), r.channels(), segments(r.segments()));
		return view(broadcasts.get(id));
	}

	@DeleteMapping("/broadcasts/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteBroadcast(@PathVariable UUID id) {
		broadcasts.delete(id);
	}

	/** Enviarme una prueba (solo a quien lo prepara). */
	@PostMapping("/broadcasts/{id}/test")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void sendTestBroadcast(@PathVariable UUID id) {
		broadcasts.test(id);
	}

	/** Programar el envío (sin fecha: ahora). */
	@PostMapping("/broadcasts/{id}/schedule")
	BroadcastView scheduleBroadcast(@PathVariable UUID id, @RequestBody(required = false) BroadcastScheduleRequest r) {
		broadcasts.schedule(id, r == null ? null : r.scheduledAt());
		return view(broadcasts.get(id));
	}

	@PostMapping("/broadcasts/{id}/cancel")
	BroadcastView cancelBroadcast(@PathVariable UUID id) {
		broadcasts.cancel(id);
		return view(broadcasts.get(id));
	}

}
