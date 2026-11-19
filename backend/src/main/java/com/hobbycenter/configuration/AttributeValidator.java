package com.hobbycenter.configuration;

import java.util.List;
import java.util.Map;

/**
 * Valida los valores de atributos de un item contra las definiciones de su schema
 * (ADR-004). Lo usa Content (Fase 4) al crear o editar items.
 */
public interface AttributeValidator {

	/** Errores encontrados; lista vacía si los valores son válidos. */
	List<ValidationError> validate(Map<String, Object> values, List<AttributeDef> definitions);

	/**
	 * @param code REQUIRED, UNKNOWN_ATTRIBUTE, INVALID_TYPE, TOO_SHORT, TOO_LONG,
	 * BELOW_MIN, ABOVE_MAX, PATTERN_MISMATCH, INVALID_OPTION, TOO_MANY_ITEMS,
	 * INVALID_DATE, INVALID_URL, INVALID_REFERENCE, INVALID_CURRENCY
	 */
	record ValidationError(String key, String code) {
	}

}
