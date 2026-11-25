package com.hobbycenter.ai.internal;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;

import com.hobbycenter.ai.AiAssistant;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;
import com.hobbycenter.shared.crypto.SecretCipher;
import com.hobbycenter.shared.web.ApiException;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Ayudas de IA (ADR-061): comprueba el permiso Premium, el límite diario, el interruptor de la
 * función y el presupuesto mensual; llama al proveedor configurado y registra el uso.
 */
@Service
class AiService implements AiAssistant, PersonalDataContributor {

	private static final Logger log = LoggerFactory.getLogger(AiService.class);

	private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

	private static final TypeReference<Map<String, Object>> OBJECT = new TypeReference<>() {
	};

	private final AiSettingsStore store;

	private final Map<String, AiProvider> providers;

	private final SecretCipher cipher;

	private final EntitlementService entitlements;

	private final JsonMapper json;

	private final Clock clock;

	AiService(AiSettingsStore store, List<AiProvider> providers, SecretCipher cipher, EntitlementService entitlements,
			JsonMapper json, Clock clock) {
		this.store = store;
		this.providers = providers.stream()
			.collect(java.util.stream.Collectors.toMap(AiProvider::code, p -> p));
		this.cipher = cipher;
		this.entitlements = entitlements;
		this.json = json;
		this.clock = clock;
	}

	Set<String> providerCodes() {
		return providers.keySet();
	}

	@Override
	public Set<String> availableFeatures() {
		AiSettingsStore.Settings s = store.load();
		if (!configured(s) || overBudget(s)) {
			return Set.of();
		}
		Set<String> out = new LinkedHashSet<>(s.features());
		out.retainAll(FEATURES);
		return out;
	}

	@Override
	public void requireAccess(UUID userId, String feature) {
		entitlements.require(userId, FEATURE);
		AiSettingsStore.Settings s = store.load();
		requireAvailable(s, feature);
	}

	@Override
	public Map<String, Object> completeJson(UUID userId, String feature, String system, String prompt,
			Map<String, Object> schema, int maxTokens) {
		entitlements.require(userId, FEATURE);
		AiSettingsStore.Settings s = store.load();
		requireAvailable(s, feature);
		Instant now = clock.instant();
		Instant today = LocalDate.ofInstant(now, ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();
		try {
			entitlements.requireBelowLimit(userId, DAILY_LIMIT, store.requestsSince(userId, today));
		}
		catch (com.hobbycenter.entitlements.EntitlementRequiredException ex) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "ai-daily-limit", "Daily AI requests used up");
		}
		AiProvider.Completion completion = call(s, system, prompt, schema, maxTokens);
		store.recordUsage(userId, feature, completion.inputTokens(), completion.outputTokens(),
				cost(s, completion.inputTokens(), completion.outputTokens()), now);
		try {
			return json.readValue(completion.json(), OBJECT);
		}
		catch (JacksonException ex) {
			log.warn("AI provider returned invalid JSON for {}", feature);
			throw new ApiException(HttpStatus.BAD_GATEWAY, "ai-failed", "The AI provider returned an invalid answer");
		}
	}

	/** Llamada de prueba desde administración (no cuenta como uso de ningún usuario). */
	Map<String, Object> test() {
		AiSettingsStore.Settings s = store.load();
		if (!configured(s)) {
			throw ApiException.unprocessable("ai-not-configured", "Provider, model and API key are required");
		}
		Map<String, Object> schema = Map.of("type", "object", "properties", Map.of("ok", Map.of("type", "boolean")),
				"required", List.of("ok"), "additionalProperties", false);
		AiProvider.Completion c = call(s, "Answer with the JSON requested.", "Return {\"ok\": true}.", schema, 200);
		try {
			return Map.of("answer", json.readValue(c.json(), OBJECT), "inputTokens", c.inputTokens(), "outputTokens",
					c.outputTokens());
		}
		catch (JacksonException ex) {
			throw new ApiException(HttpStatus.BAD_GATEWAY, "ai-failed", "The AI provider returned an invalid answer");
		}
	}

	private AiProvider.Completion call(AiSettingsStore.Settings s, String system, String prompt,
			Map<String, Object> schema, int maxTokens) {
		AiProvider provider = providers.get(s.provider());
		if (provider == null) {
			throw ApiException.unprocessable("ai-not-configured", "Unknown AI provider " + s.provider());
		}
		try {
			return provider.complete(new AiProvider.Connection(s.baseUrl(), s.model(), cipher.decrypt(s.apiKey())), system,
					prompt, schema, maxTokens);
		}
		catch (AiProvider.ProviderException ex) {
			log.warn("AI provider {} failed: {}", s.provider(), ex.getMessage());
			if (ex.refused()) {
				throw ApiException.unprocessable("ai-refused", "The AI declined to answer this request");
			}
			throw new ApiException(HttpStatus.BAD_GATEWAY, "ai-failed", "The AI provider is not responding");
		}
	}

	private void requireAvailable(AiSettingsStore.Settings s, String feature) {
		if (!configured(s) || !s.features().contains(feature) || overBudget(s)) {
			throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ai-unavailable", "This AI feature is not available now");
		}
	}

	static boolean configured(AiSettingsStore.Settings s) {
		return s.apiKey() != null && s.provider() != null && s.model() != null && !s.model().isBlank();
	}

	private boolean overBudget(AiSettingsStore.Settings s) {
		return s.monthlyBudget() != null && store.costSince(monthStart()).compareTo(s.monthlyBudget()) >= 0;
	}

	Instant monthStart() {
		return LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).withDayOfMonth(1).atStartOfDay(ZoneOffset.UTC).toInstant();
	}

	static BigDecimal cost(AiSettingsStore.Settings s, long in, long out) {
		BigDecimal priceIn = s.priceInput() == null ? BigDecimal.ZERO : s.priceInput();
		BigDecimal priceOut = s.priceOutput() == null ? BigDecimal.ZERO : s.priceOutput();
		return priceIn.multiply(BigDecimal.valueOf(in))
			.add(priceOut.multiply(BigDecimal.valueOf(out)))
			.divide(MILLION, MathContext.DECIMAL64);
	}

	// --- Datos personales ----------------------------------------------------------------

	@Override
	public String section() {
		return "ai";
	}

	@Override
	public Object export(UUID userId) {
		return Map.of("requestsByFeature", store.requestsByFeature(userId));
	}

	/** El registro de uso se conserva (gasto) pero sin el usuario. */
	@ApplicationModuleListener
	void on(UserAnonymized e) {
		store.forgetUser(e.userId());
	}

}
