package com.hobbycenter.ai.internal;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cualquier proveedor que implemente la API de chat de OpenAI ({@code POST {baseUrl}/chat/completions}
 * con {@code response_format: json_schema}): OpenAI, Mistral, Gemini (endpoint compatible),
 * OpenRouter, Ollama o un servidor propio. Permite cambiar de IA solo con la configuración.
 */
@Component
class OpenAiCompatibleProvider implements AiProvider {

	static final String CODE = "OPENAI_COMPATIBLE";

	private final RestClient http;

	private final JsonMapper json;

	private final boolean allowPrivateAddresses;

	OpenAiCompatibleProvider(JsonMapper json,
			@org.springframework.beans.factory.annotation.Value("${hobbycenter.ai.allow-private-addresses:false}") boolean allowPrivateAddresses) {
		this.json = json;
		this.allowPrivateAddresses = allowPrivateAddresses;
		var factory = new JdkClientHttpRequestFactory(
				java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
		factory.setReadTimeout(Duration.ofSeconds(60));
		this.http = RestClient.builder().requestFactory(factory).build();
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	public Completion complete(Connection connection, String system, String prompt, Map<String, Object> schema,
			int maxTokens) {
		if (connection.baseUrl() == null || connection.baseUrl().isBlank()) {
			throw new ProviderException("OpenAI-compatible provider needs a base URL", false);
		}
		if (!allowPrivateAddresses) {
			// También al llamar: el DNS puede haber cambiado desde que se guardó (ADR-112)
			try {
				com.hobbycenter.shared.web.PublicAddresses.requirePublicHost(connection.baseUrl().strip());
			}
			catch (IllegalArgumentException ex) {
				throw new ProviderException("OpenAI-compatible provider: " + ex.getMessage(), false);
			}
		}
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("model", connection.model());
		body.put("max_tokens", maxTokens);
		body.put("messages", List.of(Map.of("role", "system", "content", system), Map.of("role", "user", "content", prompt)));
		body.put("response_format",
				Map.of("type", "json_schema", "json_schema", Map.of("name", "result", "strict", true, "schema", schema)));
		JsonNode response;
		try {
			response = http.post()
				.uri(connection.baseUrl().strip().replaceAll("/+$", "") + "/chat/completions")
				.header(HttpHeaders.AUTHORIZATION, "Bearer " + connection.apiKey())
				.contentType(MediaType.APPLICATION_JSON)
				.body(json.writeValueAsString(body))
				.retrieve()
				.body(JsonNode.class);
		}
		catch (RestClientException ex) {
			throw new ProviderException("OpenAI-compatible provider: " + ex.getMessage(), ex);
		}
		if (response == null) {
			throw new ProviderException("OpenAI-compatible provider: empty response", false);
		}
		JsonNode choice = response.path("choices").path(0);
		JsonNode message = choice.path("message");
		if (!message.path("refusal").isMissingNode() && !message.path("refusal").isNull()) {
			throw new ProviderException("The provider declined the request", true);
		}
		if ("length".equals(choice.path("finish_reason").asString(""))) {
			throw new ProviderException("OpenAI-compatible provider: response cut at max_tokens", false);
		}
		String content = message.path("content").asString("");
		JsonNode usage = response.path("usage");
		return new Completion(content, usage.path("prompt_tokens").asLong(0), usage.path("completion_tokens").asLong(0));
	}

}
