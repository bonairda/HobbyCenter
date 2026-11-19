package com.hobbycenter.shared.i18n;

import java.util.Locale;
import java.util.Map;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;

import com.hobbycenter.shared.web.ApiException;

/**
 * Textos configurables {@code *_i18n} ({@code {"es": "...", "en": "..."}}, ADR-007).
 * El idioma de la petición sale de {@code Accept-Language}; {@code es} es el fallback.
 */
public final class I18n {

	public static final String FALLBACK = "es";

	public static final java.util.Set<String> LANGUAGES = java.util.Set.of("es", "en");

	private I18n() {
	}

	/** Texto en el idioma de la petición actual. */
	public static String resolve(Map<String, String> texts) {
		return resolve(texts, LocaleContextHolder.getLocale());
	}

	public static String resolve(Map<String, String> texts, Locale locale) {
		if (texts == null || texts.isEmpty()) {
			return null;
		}
		String value = texts.get(locale.getLanguage());
		if (value == null || value.isBlank()) {
			value = texts.get(FALLBACK);
		}
		if (value == null || value.isBlank()) {
			value = texts.values().stream().filter(v -> v != null && !v.isBlank()).findFirst().orElse(null);
		}
		return value;
	}

	/**
	 * Valida un texto i18n de entrada: idiomas conocidos y {@code es} obligatorio si
	 * {@code required}. Devuelve una copia sin entradas vacías.
	 */
	public static Map<String, String> validate(String field, Map<String, String> texts, boolean required) {
		Map<String, String> clean = new java.util.LinkedHashMap<>();
		if (texts != null) {
			texts.forEach((lang, value) -> {
				if (!LANGUAGES.contains(lang)) {
					throw new ApiException(HttpStatus.BAD_REQUEST, "validation",
							field + ": unsupported language '" + lang + "'");
				}
				if (value != null && !value.isBlank()) {
					clean.put(lang, value.trim());
				}
			});
		}
		if (required && !clean.containsKey(FALLBACK)) {
			throw new ApiException(HttpStatus.BAD_REQUEST, "validation", field + ": text in '" + FALLBACK + "' is required");
		}
		return clean;
	}

}
