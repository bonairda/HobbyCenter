package com.hobbycenter.notification.internal;

import java.io.IOException;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;

import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;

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
	Map<String, Boolean> sendScanCameraFrame(HttpServletRequest request) throws IOException {
		byte[] jpeg = request.getInputStream().readNBytes(CameraRelay.MAX_BYTES + 1);
		if (jpeg.length > CameraRelay.MAX_BYTES || jpeg.length < 3 || (jpeg[0] & 0xff) != 0xff || (jpeg[1] & 0xff) != 0xd8) {
			throw ApiException.badRequest("validation", "JPEG up to " + CameraRelay.MAX_BYTES + " bytes");
		}
		return Map.of("watching", relay.put(CurrentUser.id(), jpeg));
	}

}
