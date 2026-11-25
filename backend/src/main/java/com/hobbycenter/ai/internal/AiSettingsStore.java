package com.hobbycenter.ai.internal;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Configuración de la IA (una fila en {@code ai_settings}) y registro de uso ({@code ai_usage}). */
@Component
class AiSettingsStore {

	private static final TypeReference<Set<String>> SET = new TypeReference<>() {
	};

	private final JdbcClient jdbc;

	private final JsonMapper json;

	AiSettingsStore(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	/**
	 * @param apiKey clave cifrada (null = sin configurar)
	 * @param priceInput / priceOutput dólares por millón de tokens, para estimar el coste
	 * @param monthlyBudget tope de gasto estimado al mes en dólares (null = sin tope)
	 * @param features funciones activadas
	 */
	record Settings(String provider, String baseUrl, String model, byte[] apiKey, BigDecimal priceInput,
			BigDecimal priceOutput, BigDecimal monthlyBudget, Set<String> features) {
	}

	Settings load() {
		return jdbc.sql("""
				SELECT provider, base_url, model, api_key, price_input_per_mtok, price_output_per_mtok, monthly_budget_usd, features
				FROM ai_settings WHERE id = 1
				""")
			.query((rs, i) -> new Settings(rs.getString("provider"), rs.getString("base_url"), rs.getString("model"),
					rs.getBytes("api_key"), rs.getBigDecimal("price_input_per_mtok"), rs.getBigDecimal("price_output_per_mtok"),
					rs.getBigDecimal("monthly_budget_usd"), json.readValue(rs.getString("features"), SET)))
			.single();
	}

	void save(Settings s, UUID userId, Instant now) {
		jdbc.sql("""
				UPDATE ai_settings SET provider = :provider, base_url = :baseUrl, model = :model, api_key = :apiKey,
				  price_input_per_mtok = :priceInput, price_output_per_mtok = :priceOutput, monthly_budget_usd = :budget,
				  features = CAST(:features AS jsonb), updated_at = :now, updated_by = :user
				WHERE id = 1
				""")
			.param("provider", s.provider())
			.param("baseUrl", s.baseUrl())
			.param("model", s.model())
			.param("apiKey", s.apiKey())
			.param("priceInput", s.priceInput())
			.param("priceOutput", s.priceOutput())
			.param("budget", s.monthlyBudget())
			.param("features", json.writeValueAsString(s.features()))
			.param("now", Timestamp.from(now))
			.param("user", userId)
			.update();
	}

	void recordUsage(UUID userId, String feature, long inputTokens, long outputTokens, BigDecimal cost, Instant now) {
		jdbc.sql("""
				INSERT INTO ai_usage (id, user_id, feature, input_tokens, output_tokens, cost_usd, created_at)
				VALUES (:id, :user, :feature, :in, :out, :cost, :now)
				""")
			.param("id", UUID.randomUUID())
			.param("user", userId)
			.param("feature", feature)
			.param("in", inputTokens)
			.param("out", outputTokens)
			.param("cost", cost)
			.param("now", Timestamp.from(now))
			.update();
	}

	long requestsSince(UUID userId, Instant since) {
		return jdbc.sql("SELECT count(*) FROM ai_usage WHERE user_id = :user AND created_at >= :since")
			.param("user", userId)
			.param("since", Timestamp.from(since))
			.query(Long.class)
			.single();
	}

	BigDecimal costSince(Instant since) {
		return jdbc.sql("SELECT coalesce(sum(cost_usd), 0) FROM ai_usage WHERE created_at >= :since")
			.param("since", Timestamp.from(since))
			.query(BigDecimal.class)
			.single();
	}

	/** Uso por función desde {@code since}: peticiones, tokens y coste. */
	record FeatureUsage(String feature, long requests, long inputTokens, long outputTokens, BigDecimal cost) {
	}

	List<FeatureUsage> usageSince(Instant since) {
		return jdbc.sql("""
				SELECT feature, count(*) AS requests, coalesce(sum(input_tokens), 0) AS input_tokens,
				       coalesce(sum(output_tokens), 0) AS output_tokens, coalesce(sum(cost_usd), 0) AS cost
				FROM ai_usage WHERE created_at >= :since GROUP BY feature ORDER BY feature
				""")
			.param("since", Timestamp.from(since))
			.query((rs, i) -> new FeatureUsage(rs.getString("feature"), rs.getLong("requests"), rs.getLong("input_tokens"),
					rs.getLong("output_tokens"), rs.getBigDecimal("cost")))
			.list();
	}

	/** Datos personales: peticiones del usuario por función (exportación RGPD). */
	Map<String, Long> requestsByFeature(UUID userId) {
		Map<String, Long> out = new LinkedHashMap<>();
		jdbc.sql("SELECT feature, count(*) AS n FROM ai_usage WHERE user_id = :user GROUP BY feature ORDER BY feature")
			.param("user", userId)
			.query((rs, i) -> out.put(rs.getString("feature"), rs.getLong("n")))
			.list();
		return out;
	}

	void forgetUser(UUID userId) {
		jdbc.sql("UPDATE ai_usage SET user_id = NULL WHERE user_id = :user").param("user", userId).update();
	}

}
