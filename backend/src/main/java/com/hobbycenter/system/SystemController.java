package com.hobbycenter.system;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Información pública de la plataforma. Usado por el frontend para comprobar la
 * conexión con la API.
 */
@RestController
@RequestMapping("/api/v1/system")
class SystemController {

	record SystemInfo(@Schema(requiredMode = REQUIRED) String name, @Schema(requiredMode = REQUIRED) String version,
			@Schema(requiredMode = REQUIRED) Instant serverTime) {
	}

	private final String version;

	SystemController(@Value("${info.app.version:dev}") String version) {
		this.version = version;
	}

	@GetMapping("/info")
	SystemInfo info() {
		return new SystemInfo("HobbyCenter", version, Instant.now());
	}

}
