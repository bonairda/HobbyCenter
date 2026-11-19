package com.hobbycenter.configuration;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Definición de un atributo de un schema publicado (vista inmutable para otros módulos).
 *
 * @param options valores permitidos para ENUM / MULTI_ENUM
 * @param rules reglas opcionales de validación
 */
public record AttributeDef(String key, Map<String, String> label, AttributeType type, boolean required,
		List<Option> options, Rules rules, boolean searchable, boolean filterable, int sortOrder, String groupKey) {

	public record Option(String value, Map<String, String> label) {
	}

	/**
	 * @param minLength / maxLength para STRING, TEXT y URL
	 * @param min / max para INTEGER, DECIMAL y MONEY (importe en céntimos)
	 * @param pattern expresión regular para STRING
	 * @param maxItems máximo de valores para MULTI_ENUM
	 */
	public record Rules(Integer minLength, Integer maxLength, BigDecimal min, BigDecimal max, String pattern,
			Integer maxItems) {

		public static final Rules NONE = new Rules(null, null, null, null, null, null);

	}

}
