package com.hobbycenter.ai.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.ai.AiAssistant;
import com.hobbycenter.shared.crypto.SecretCipher;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;

/** Estado público de las ayudas de IA y su configuración en administración (ADR-061). */
@RestController
@RequestMapping("/api/v1")
class AiController {

	private final AiService service;

	private final AiSettingsStore store;

	private final SecretCipher cipher;

	private final Clock clock;

	/** Un proveedor propio en la red interna (p. ej., un modelo en el mismo servidor) solo si se permite expresamente. */
	private final boolean allowPrivateAddresses;

	AiController(AiService service, AiSettingsStore store, SecretCipher cipher, Clock clock,
			@org.springframework.beans.factory.annotation.Value("${hobbycenter.ai.allow-private-addresses:false}") boolean allowPrivateAddresses) {
		this.allowPrivateAddresses = allowPrivateAddresses;
		this.service = service;
		this.store = store;
		this.cipher = cipher;
		this.clock = clock;
	}

	/** @param features funciones de IA disponibles ahora (para mostrar sus botones) */
	record AiStatusView(@Schema(requiredMode = REQUIRED) Set<String> features) {
	}

	record AiUsageView(@Schema(requiredMode = REQUIRED) String feature, @Schema(requiredMode = REQUIRED) long requests,
			@Schema(requiredMode = REQUIRED) long inputTokens, @Schema(requiredMode = REQUIRED) long outputTokens,
			@Schema(requiredMode = REQUIRED) BigDecimal cost) {
	}

	/**
	 * @param hasApiKey hay una clave guardada (nunca se devuelve)
	 * @param providers proveedores que admite el servidor
	 * @param monthCost coste estimado del mes en curso (dólares)
	 */
	record AiSettingsView(@Schema(requiredMode = REQUIRED) String provider, String baseUrl,
			@Schema(requiredMode = REQUIRED) String model, @Schema(requiredMode = REQUIRED) boolean hasApiKey,
			BigDecimal priceInputPerMtok, BigDecimal priceOutputPerMtok, BigDecimal monthlyBudgetUsd,
			@Schema(requiredMode = REQUIRED) Set<String> features, @Schema(requiredMode = REQUIRED) Set<String> providers,
			@Schema(requiredMode = REQUIRED) BigDecimal monthCost, @Schema(requiredMode = REQUIRED) List<AiUsageView> usage) {
	}

	/** @param apiKey null = mantener la guardada; "" = borrarla */
	record AiSettingsRequest(String provider, String baseUrl, String model, String apiKey, BigDecimal priceInputPerMtok,
			BigDecimal priceOutputPerMtok, BigDecimal monthlyBudgetUsd, Set<String> features) {
	}

	@GetMapping("/ai/status")
	AiStatusView getAiStatus() {
		return new AiStatusView(service.availableFeatures());
	}

	@GetMapping("/admin/ai")
	@PreAuthorize("hasAuthority('ai.manage')")
	AiSettingsView getAiSettings() {
		return view(store.load());
	}

	@PutMapping("/admin/ai")
	@PreAuthorize("hasAuthority('ai.manage')")
	AiSettingsView updateAiSettings(@RequestBody AiSettingsRequest r) {
		AiSettingsStore.Settings current = store.load();
		if (r.provider() == null || !service.providerCodes().contains(r.provider())) {
			throw ApiException.badRequest("validation", "provider: one of " + service.providerCodes());
		}
		if (r.model() == null || r.model().isBlank() || r.model().length() > 100) {
			throw ApiException.badRequest("validation", "model: required (max 100)");
		}
		String baseUrl = r.baseUrl() == null || r.baseUrl().isBlank() ? null : r.baseUrl().strip();
		if (baseUrl != null && (!baseUrl.matches("https?://\\S+") || baseUrl.length() > 300)) {
			throw ApiException.badRequest("validation", "baseUrl: http(s) URL");
		}
		if (baseUrl != null && !allowPrivateAddresses) {
			// Que la URL no sirva para llegar a la red interna del servidor (ADR-112)
			if (!baseUrl.startsWith("https://")) {
				throw ApiException.badRequest("validation", "baseUrl: https URL");
			}
			try {
				com.hobbycenter.shared.web.PublicAddresses.requirePublicHost(baseUrl);
			}
			catch (IllegalArgumentException ex) {
				throw ApiException.badRequest("validation", "baseUrl: " + ex.getMessage());
			}
		}
		if (OpenAiCompatibleProvider.CODE.equals(r.provider()) && baseUrl == null) {
			throw ApiException.badRequest("validation", "baseUrl: required for " + OpenAiCompatibleProvider.CODE);
		}
		for (BigDecimal v : new BigDecimal[] { r.priceInputPerMtok(), r.priceOutputPerMtok(), r.monthlyBudgetUsd() }) {
			if (v != null && v.signum() < 0) {
				throw ApiException.badRequest("validation", "prices and budget must be >= 0");
			}
		}
		Set<String> features = new LinkedHashSet<>(r.features() == null ? Set.of() : r.features());
		if (!AiAssistant.FEATURES.containsAll(features)) {
			throw ApiException.badRequest("validation", "features: " + AiAssistant.FEATURES);
		}
		byte[] key = current.apiKey();
		if (r.apiKey() != null) {
			key = r.apiKey().isBlank() ? null : cipher.encrypt(r.apiKey().strip());
		}
		AiSettingsStore.Settings next = new AiSettingsStore.Settings(r.provider(), baseUrl, r.model().strip(), key,
				r.priceInputPerMtok(), r.priceOutputPerMtok(), r.monthlyBudgetUsd(), features);
		store.save(next, CurrentUser.id(), clock.instant());
		return view(next);
	}

	/** Prueba la conexión con una petición mínima. */
	@PostMapping("/admin/ai/test")
	@PreAuthorize("hasAuthority('ai.manage')")
	Map<String, Object> testAiProvider() {
		return service.test();
	}

	private AiSettingsView view(AiSettingsStore.Settings s) {
		List<AiUsageView> usage = store.usageSince(service.monthStart())
			.stream()
			.map(u -> new AiUsageView(u.feature(), u.requests(), u.inputTokens(), u.outputTokens(), u.cost()))
			.toList();
		BigDecimal monthCost = usage.stream().map(AiUsageView::cost).reduce(BigDecimal.ZERO, BigDecimal::add);
		return new AiSettingsView(s.provider(), s.baseUrl(), s.model(), s.apiKey() != null, s.priceInput(), s.priceOutput(),
				s.monthlyBudget(), s.features(), new java.util.TreeSet<>(service.providerCodes()), monthCost, usage);
	}

}
