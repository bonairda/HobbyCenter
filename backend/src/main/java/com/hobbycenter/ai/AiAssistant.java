package com.hobbycenter.ai;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Ayudas de IA para otros módulos (ADR-061). Cada petición exige el permiso del plan
 * {@link #FEATURE} (Premium), respeta el límite diario {@link #DAILY_LIMIT}, el interruptor de
 * la función y el presupuesto mensual, y queda registrada (tokens y coste estimado).
 */
public interface AiAssistant {

	/** Permiso del plan que da acceso a las ayudas de IA (solo Premium). */
	String FEATURE = "ai.assist";

	/** Peticiones de IA por usuario y día (límite del plan; null = sin límite). */
	String DAILY_LIMIT = "ai.daily_requests";

	/** Autocompletar los atributos al proponer un item. */
	String AUTOCOMPLETE = "AUTOCOMPLETE";

	/** Resumen (y traducción) de una noticia. */
	String NEWS_SUMMARY = "NEWS_SUMMARY";

	Set<String> FEATURES = Set.of(AUTOCOMPLETE, NEWS_SUMMARY);

	/** Funciones listas para usarse ahora: proveedor configurado, activadas y con presupuesto. */
	Set<String> availableFeatures();

	/** Exige el permiso Premium y que la función esté disponible (sin gastar una petición). */
	void requireAccess(UUID userId, String feature);

	/**
	 * Pide al modelo un JSON que cumpla {@code schema} (JSON Schema de un objeto).
	 * @param system instrucciones fijas de la tarea
	 * @param prompt datos de esta petición
	 * @return el objeto devuelto por el modelo
	 * @throws com.hobbycenter.shared.web.ApiException 403 sin Premium, 429 al pasar el límite
	 * diario, 503 si la función no está disponible, 502 si el proveedor falla
	 */
	Map<String, Object> completeJson(UUID userId, String feature, String system, String prompt,
			Map<String, Object> schema, int maxTokens);

}
