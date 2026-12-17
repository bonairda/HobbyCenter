package com.hobbycenter.configuration.internal;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Currency;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.AttributeDef.Option;
import com.hobbycenter.configuration.AttributeDef.Rules;
import com.hobbycenter.configuration.AttributeValidator;

/**
 * Validación de atributos dinámicos. Formato de los valores (JSON):
 * <ul>
 * <li>STRING, TEXT, URL: texto</li>
 * <li>INTEGER: entero; DECIMAL: número</li>
 * <li>BOOLEAN: true/false</li>
 * <li>DATE: "AAAA-MM-DD"</li>
 * <li>ENUM: valor de una opción; MULTI_ENUM: lista de valores sin repetir</li>
 * <li>ITEM_REF: UUID de un item (su existencia la comprueba Content)</li>
 * <li>MONEY: {"amount": céntimos (entero), "currency": "EUR"}</li>
 * </ul>
 * Un valor null equivale a ausente.
 */
@Component
class DefaultAttributeValidator implements AttributeValidator {

	@Override
	public List<ValidationError> validate(Map<String, Object> values, List<AttributeDef> definitions) {
		Map<String, Object> input = values == null ? Map.of() : values;
		List<ValidationError> errors = new ArrayList<>();
		Set<String> known = definitions.stream().map(AttributeDef::key).collect(Collectors.toSet());
		input.keySet()
			.stream()
			.filter(k -> !known.contains(k))
			.sorted()
			.forEach(k -> errors.add(new ValidationError(k, "UNKNOWN_ATTRIBUTE")));

		for (AttributeDef def : definitions) {
			Object value = input.get(def.key());
			if (isEmpty(value)) {
				if (def.required()) {
					errors.add(new ValidationError(def.key(), "REQUIRED"));
				}
				continue;
			}
			String code = check(def, value);
			if (code != null) {
				errors.add(new ValidationError(def.key(), code));
			}
		}
		return errors;
	}

	private static boolean isEmpty(Object value) {
		return value == null || (value instanceof String s && s.isBlank())
				|| (value instanceof Collection<?> c && c.isEmpty());
	}

	private static String check(AttributeDef def, Object value) {
		Rules rules = def.rules() == null ? Rules.NONE : def.rules();
		return switch (def.type()) {
			case STRING, TEXT -> value instanceof String s ? checkText(s, rules, def.type() == com.hobbycenter.configuration.AttributeType.STRING) : "INVALID_TYPE";
			case URL -> value instanceof String s ? checkUrl(s, rules) : "INVALID_TYPE";
			case INTEGER -> isInteger(value) ? checkRange(new BigDecimal(value.toString()), rules) : "INVALID_TYPE";
			case DECIMAL -> value instanceof Number n ? checkRange(new BigDecimal(n.toString()), rules) : "INVALID_TYPE";
			case BOOLEAN -> value instanceof Boolean ? null : "INVALID_TYPE";
			case DATE -> value instanceof String s ? checkDate(s) : "INVALID_TYPE";
			// Sin opciones, la lista es abierta: vale cualquier valor (salen de los datos, ADR-139)
			case ENUM -> !(value instanceof String s) ? "INVALID_TYPE"
					: open(def) ? checkText(s, rules, true) : optionValues(def).contains(s) ? null : "INVALID_OPTION";
			case MULTI_ENUM -> checkMultiEnum(def, value, rules);
			case ITEM_REF -> value instanceof String s ? checkUuid(s) : "INVALID_TYPE";
			case MONEY -> checkMoney(value, rules);
		};
	}

	private static String checkText(String s, Rules rules, boolean singleLine) {
		String length = checkLength(s, rules);
		if (length != null) {
			return length;
		}
		if (singleLine && rules.pattern() != null) {
			try {
				if (!Pattern.compile(rules.pattern()).matcher(s).matches()) {
					return "PATTERN_MISMATCH";
				}
			}
			catch (PatternSyntaxException ex) {
				return "PATTERN_MISMATCH";
			}
		}
		return null;
	}

	private static String checkLength(String s, Rules rules) {
		if (rules.minLength() != null && s.length() < rules.minLength()) {
			return "TOO_SHORT";
		}
		if (rules.maxLength() != null && s.length() > rules.maxLength()) {
			return "TOO_LONG";
		}
		return null;
	}

	private static String checkUrl(String s, Rules rules) {
		String length = checkLength(s, rules);
		if (length != null) {
			return length;
		}
		try {
			URI uri = URI.create(s);
			boolean http = "http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme());
			return http && uri.getHost() != null ? null : "INVALID_URL";
		}
		catch (IllegalArgumentException ex) {
			return "INVALID_URL";
		}
	}

	private static boolean isInteger(Object value) {
		if (value instanceof Integer || value instanceof Long || value instanceof Short) {
			return true;
		}
		if (value instanceof Number n) {
			BigDecimal d = new BigDecimal(n.toString());
			return d.stripTrailingZeros().scale() <= 0;
		}
		return false;
	}

	private static String checkRange(BigDecimal number, Rules rules) {
		if (rules.min() != null && number.compareTo(rules.min()) < 0) {
			return "BELOW_MIN";
		}
		if (rules.max() != null && number.compareTo(rules.max()) > 0) {
			return "ABOVE_MAX";
		}
		return null;
	}

	private static String checkDate(String s) {
		try {
			LocalDate.parse(s);
			return null;
		}
		catch (DateTimeParseException ex) {
			return "INVALID_DATE";
		}
	}

	private static boolean open(AttributeDef def) {
		return def.options() == null || def.options().isEmpty();
	}

	private static Set<String> optionValues(AttributeDef def) {
		return def.options() == null ? Set.of()
				: def.options().stream().map(Option::value).collect(Collectors.toSet());
	}

	private static String checkMultiEnum(AttributeDef def, Object value, Rules rules) {
		if (!(value instanceof Collection<?> values)) {
			return "INVALID_TYPE";
		}
		Set<String> allowed = optionValues(def);
		Set<Object> seen = new HashSet<>();
		for (Object v : values) {
			if (!(v instanceof String s) || !(open(def) || allowed.contains(s)) || !seen.add(s)) {
				return "INVALID_OPTION";
			}
			String length = open(def) ? checkLength(s, rules) : null;
			if (length != null) {
				return length;
			}
		}
		if (rules.maxItems() != null && values.size() > rules.maxItems()) {
			return "TOO_MANY_ITEMS";
		}
		return null;
	}

	private static String checkUuid(String s) {
		try {
			UUID.fromString(s);
			return null;
		}
		catch (IllegalArgumentException ex) {
			return "INVALID_REFERENCE";
		}
	}

	private static String checkMoney(Object value, Rules rules) {
		if (!(value instanceof Map<?, ?> money) || !isInteger(money.get("amount"))
				|| !(money.get("currency") instanceof String currency)) {
			return "INVALID_TYPE";
		}
		try {
			Currency.getInstance(currency);
		}
		catch (IllegalArgumentException ex) {
			return "INVALID_CURRENCY";
		}
		return checkRange(new BigDecimal(money.get("amount").toString()), rules);
	}

}
