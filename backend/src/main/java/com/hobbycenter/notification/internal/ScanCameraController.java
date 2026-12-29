package com.hobbycenter.notification.internal;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;

import com.hobbycenter.notification.internal.CameraFilm.FilmState;
import com.hobbycenter.notification.internal.CameraRelay.CameraCall;
import com.hobbycenter.notification.internal.CameraRelay.CameraStatus;
import com.hobbycenter.notification.internal.CameraRelay.CameraVisit;
import com.hobbycenter.notification.internal.CameraRelay.CameraWatch;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * La cámara del móvil vista en otra pantalla (ADR-359). Fuera del cliente generado: son imágenes sueltas,
 * varias por segundo, y la web las pide y las envía ella misma ({@code camera-mirror.ts}).
 */
@Hidden
@RestController
@RequestMapping("/api/v1/me/scan-camera")
class ScanCameraController {

	private static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1,60}");

	private static final Set<Integer> LINES = Set.of(0, 360, 720, 1080);

	private static final Logger log = LoggerFactory.getLogger(ScanCameraController.class);

	private final CameraRelay relay;

	private final CameraFilm film;

	ScanCameraController(CameraRelay relay, CameraFilm film) {
		this.relay = relay;
		this.film = film;
	}

	@GetMapping
	CameraStatus scanCameraWatched() {
		return relay.status(CurrentUser.id());
	}

	@GetMapping("/stream")
	DeferredResult<ResponseEntity<byte[]>> nextScanCameraFrame(@RequestParam(defaultValue = "0") long seen,
			@RequestParam(required = false) UUID visit, @RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section) {
		// Con ellos se arma la dirección que abre el móvil: solo códigos
		if (hobby != null && !CODE.matcher(hobby).matches() || section != null && !CODE.matcher(section).matches()) {
			throw ApiException.badRequest("validation", "hobby and section must be codes");
		}
		return relay.next(CurrentUser.id(), seen,
				visit == null || hobby == null ? null : new CameraVisit(visit, hobby, section));
	}

	@PutMapping(value = "/stream", consumes = "image/jpeg")
	CameraWatch sendScanCameraFrame(HttpServletRequest request) throws IOException {
		byte[] jpeg = request.getInputStream().readNBytes(CameraRelay.MAX_BYTES + 1);
		if (jpeg.length > CameraRelay.MAX_BYTES || jpeg.length < 3 || (jpeg[0] & 0xff) != 0xff || (jpeg[1] & 0xff) != 0xd8) {
			throw ApiException.badRequest("validation", "JPEG up to " + CameraRelay.MAX_BYTES + " bytes");
		}
		UUID userId = CurrentUser.id();
		return relay.put(userId, jpeg).withFilm(film.state(userId));
	}

	/** El vídeo según llega del móvil, cuando los dos no se pueden conectar directamente (ADR-366). */
	@GetMapping("/stream/film")
	ResponseEntity<ResponseBodyEmitter> watchScanCameraFilm() {
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_OCTET_STREAM)
			.cacheControl(CacheControl.noStore())
			.body(film.open(CurrentUser.id()));
	}

	@PostMapping(value = "/stream/film", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
	CameraWatch sendScanCameraFilm(@RequestParam("film") UUID id, @RequestParam long n,
			@RequestParam(defaultValue = "false") boolean key, HttpServletRequest request) throws IOException {
		byte[] bytes = request.getInputStream().readNBytes(CameraFilm.MAX_BYTES + 1);
		if (bytes.length > CameraFilm.MAX_BYTES || bytes.length == 0 || n < 0) {
			throw ApiException.badRequest("validation", "Up to " + CameraFilm.MAX_BYTES + " bytes");
		}
		UUID userId = CurrentUser.id();
		FilmState state = film.put(userId, id, n, key, bytes);
		return state.wanted() ? relay.filming(userId).withFilm(state) : CameraWatch.NOBODY;
	}

	/** La resolución con la que se quiere ver; si van directos, se lo dice una pantalla a la otra. */
	@PostMapping("/stream/film/quality")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void askScanCameraQuality(@RequestParam int lines) {
		if (!LINES.contains(lines)) {
			throw ApiException.badRequest("validation", "lines: " + LINES);
		}
		film.lines(CurrentUser.id(), lines);
	}

	/** Cómo llegar a un dispositivo (SDP de WebRTC): solo pasa de uno a otro, no se guarda. */
	record ScanCameraCallRequest(@NotNull UUID id, @NotBlank @Size(max = 20_000) @Pattern(regexp = "(?s)v=0.*") String sdp) {

		CameraCall call() {
			return new CameraCall(id, sdp);
		}

	}

	@PostMapping("/stream/call")
	DeferredResult<ResponseEntity<CameraCall>> callScanCamera(@Valid @RequestBody ScanCameraCallRequest r) {
		return relay.call(CurrentUser.id(), r.call());
	}

	/** Cómo le va a cada dispositivo, para saber qué falla en un móvil que no se tiene delante (ADR-368). */
	record ScanCameraReport(@NotNull @Pattern(regexp = "phone|computer") String from,
			@NotNull @Pattern(regexp = "[\\w .,:/()-]{1,200}") String text) {
	}

	@PostMapping("/report")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void reportScanCamera(@Valid @RequestBody ScanCameraReport r) {
		log.info("Phone camera, {}: {}", r.from(), r.text());
	}

	@PostMapping("/answer")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void answerScanCamera(@Valid @RequestBody ScanCameraCallRequest r) {
		relay.answer(CurrentUser.id(), r.call());
	}

}
