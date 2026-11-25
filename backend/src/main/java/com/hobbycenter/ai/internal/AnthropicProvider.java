package com.hobbycenter.ai.internal;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.JsonOutputFormat;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;

/**
 * Claude con el SDK oficial de Anthropic (proveedor por defecto, modelo {@code claude-haiku-5-5}).
 * Salida estructurada con JSON Schema ({@code output_config.format}) y esfuerzo bajo: son
 * tareas de extracción y resumen, no de razonamiento largo.
 */
@Component
class AnthropicProvider implements AiProvider {

	static final String CODE = "ANTHROPIC";

	/** Un cliente por clave y URL (el cliente mantiene su conjunto de conexiones). */
	private final Map<String, AnthropicClient> clients = new ConcurrentHashMap<>();

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public Completion complete(Connection connection, String system, String prompt, Map<String, Object> schema,
			int maxTokens) {
		MessageCreateParams params = MessageCreateParams.builder()
			.model(connection.model())
			.maxTokens(maxTokens)
			.system(system)
			.addUserMessage(prompt)
			.outputConfig(OutputConfig.builder()
				.effort(OutputConfig.Effort.LOW)
				.format(JsonOutputFormat.builder()
					.schema(JsonOutputFormat.Schema.builder()
						.additionalProperties(schema.entrySet()
							.stream()
							.collect(Collectors.toMap(Map.Entry::getKey, e -> JsonValue.from(e.getValue()))))
						.build())
					.build())
				.build())
			.build();
		Message response;
		try {
			response = client(connection).messages().create(params);
		}
		catch (AnthropicException ex) {
			throw new ProviderException("Claude: " + ex.getMessage(), ex);
		}
		StopReason stop = response.stopReason().orElse(null);
		if (StopReason.REFUSAL.equals(stop)) {
			throw new ProviderException("Claude declined the request", true);
		}
		if (StopReason.MAX_TOKENS.equals(stop)) {
			throw new ProviderException("Claude: response cut at max_tokens", false);
		}
		String json = response.content()
			.stream()
			.flatMap(block -> block.text().stream())
			.map(t -> t.text())
			.collect(Collectors.joining());
		return new Completion(json, response.usage().inputTokens(), response.usage().outputTokens());
	}

	private AnthropicClient client(Connection connection) {
		String base = connection.baseUrl() == null || connection.baseUrl().isBlank() ? "" : connection.baseUrl().strip();
		return clients.computeIfAbsent(base + "|" + connection.apiKey(), k -> {
			if (clients.size() > 4) {
				clients.clear();
			}
			var builder = AnthropicOkHttpClient.builder()
				.apiKey(connection.apiKey())
				.timeout(Duration.ofSeconds(60))
				.maxRetries(2);
			if (!base.isEmpty()) {
				builder.baseUrl(base);
			}
			return builder.build();
		});
	}

}
