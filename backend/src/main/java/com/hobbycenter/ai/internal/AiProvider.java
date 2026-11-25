package com.hobbycenter.ai.internal;

import java.util.Map;

/**
 * Un tipo de proveedor de IA. Cambiar de proveedor o de modelo es configuración
 * ({@code /admin/ai}), no código: basta con que el proveedor hable uno de estos protocolos.
 */
interface AiProvider {

	/** Código guardado en {@code ai_settings.provider}. */
	String code();

	/** Pide un objeto JSON que cumpla {@code schema}. */
	Completion complete(Connection connection, String system, String prompt, Map<String, Object> schema,
			int maxTokens);

	/** Datos de conexión (de {@code ai_settings}). */
	record Connection(String baseUrl, String model, String apiKey) {
	}

	/** Respuesta: el JSON en texto y los tokens consumidos. */
	record Completion(String json, long inputTokens, long outputTokens) {
	}

	/** Fallo del proveedor (red, credenciales, límites) o respuesta rechazada. */
	class ProviderException extends RuntimeException {

		private final boolean refused;

		ProviderException(String message, boolean refused) {
			super(message);
			this.refused = refused;
		}

		ProviderException(String message, Throwable cause) {
			super(message, cause);
			this.refused = false;
		}

		boolean refused() {
			return refused;
		}

	}

}
