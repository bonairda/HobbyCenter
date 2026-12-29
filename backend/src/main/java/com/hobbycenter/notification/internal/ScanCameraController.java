package com.hobbycenter.notification.internal;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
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

import com.hobbycenter.notification.internal.CameraRelay.CameraCall;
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

	private final CameraRelay relay;

	ScanCameraController(CameraRelay relay) {
		this.relay = relay;
	}

	@GetMapping
	Map<String, Boolean> scanCameraWatched() {
		return Map.of("watching", relay.watched(CurrentUser.id()));
	}

	@GetMapping("/stream")
	DeferredResult<ResponseEntity<byte[]>> nextScanCameraFrame(@RequestParam(defaultValue = "0") long seen) {
		return relay.next(CurrentUser.id(), seen);
	}

	@PutMapping(value = "/stream", consumes = "image/jpeg")
	CameraWatch sendScanCameraFrame(HttpServletRequest request) throws IOException {
		byte[] jpeg = request.getInputStream().readNBytes(CameraRelay.MAX_BYTES + 1);
		if (jpeg.length > CameraRelay.MAX_BYTES || jpeg.length < 3 || (jpeg[0] & 0xff) != 0xff || (jpeg[1] & 0xff) != 0xd8) {
			throw ApiException.badRequest("validation", "JPEG up to " + CameraRelay.MAX_BYTES + " bytes");
		}
		return relay.put(CurrentUser.id(), jpeg);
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

	@PostMapping("/answer")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void answerScanCamera(@Valid @RequestBody ScanCameraCallRequest r) {
		relay.answer(CurrentUser.id(), r.call());
	}

}
