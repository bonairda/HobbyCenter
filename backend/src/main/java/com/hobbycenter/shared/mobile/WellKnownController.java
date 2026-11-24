package com.hobbycenter.shared.mobile;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Hidden;

/**
 * Asociación del dominio con la app Android (Digital Asset Links): con ella Android abre los
 * enlaces de HobbyCenter directamente en la app (App Links) y no en el navegador (ADR-058).
 */
@Hidden
@RestController
@EnableConfigurationProperties(MobileAppProperties.class)
class WellKnownController {

	private final MobileAppProperties props;

	WellKnownController(MobileAppProperties props) {
		this.props = props;
	}

	@GetMapping(value = "/.well-known/assetlinks.json", produces = "application/json")
	ResponseEntity<List<Map<String, Object>>> assetLinks() {
		List<String> fingerprints = props.androidCertSha256()
			.stream()
			.map(String::strip)
			.filter(f -> f.matches("([0-9A-Fa-f]{2}:){31}[0-9A-Fa-f]{2}"))
			.map(String::toUpperCase)
			.toList();
		List<Map<String, Object>> statements = fingerprints.isEmpty() ? List.of()
				: List.of(Map.of("relation", List.of("delegate_permission/common.handle_all_urls"), "target",
						Map.of("namespace", "android_app", "package_name", props.androidPackage(),
								"sha256_cert_fingerprints", fingerprints)));
		return ResponseEntity.ok().cacheControl(CacheControl.maxAge(java.time.Duration.ofHours(1)).cachePublic()).body(statements);
	}

}
