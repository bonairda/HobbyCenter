package com.hobbycenter.configuration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.hobbycenter.configuration.AttributeDef;
import com.hobbycenter.configuration.AttributeDef.Option;
import com.hobbycenter.configuration.AttributeDef.Rules;
import com.hobbycenter.configuration.AttributeType;
import com.hobbycenter.configuration.AttributeValidator.ValidationError;

class DefaultAttributeValidatorTests {

	private final DefaultAttributeValidator validator = new DefaultAttributeValidator();

	private static AttributeDef def(String key, AttributeType type, boolean required, Rules rules, String... options) {
		List<Option> opts = java.util.Arrays.stream(options).map(o -> new Option(o, Map.of("es", o))).toList();
		return new AttributeDef(key, Map.of("es", key), type, required, opts, rules, false, false, 0, null);
	}

	private static final List<AttributeDef> GAME = List.of(
			def("title", AttributeType.STRING, true, new Rules(1, 20, null, null, null, null)),
			def("code", AttributeType.STRING, false, new Rules(null, null, null, null, "^[A-Z]{3}-\\d+$", null)),
			def("players", AttributeType.INTEGER, false, new Rules(null, null, BigDecimal.ONE, BigDecimal.TEN, null, null)),
			def("rating", AttributeType.DECIMAL, false, Rules.NONE),
			def("online", AttributeType.BOOLEAN, false, Rules.NONE),
			def("released", AttributeType.DATE, false, Rules.NONE),
			def("pegi", AttributeType.ENUM, false, Rules.NONE, "3", "7", "12", "16", "18"),
			def("platforms", AttributeType.MULTI_ENUM, false, new Rules(null, null, null, null, null, 2), "PS5", "XBOX", "PC"),
			def("website", AttributeType.URL, false, Rules.NONE),
			def("dlcOf", AttributeType.ITEM_REF, false, Rules.NONE),
			def("price", AttributeType.MONEY, false, new Rules(null, null, BigDecimal.ZERO, null, null, null)));

	@Test
	void validValuesPass() {
		Map<String, Object> values = new HashMap<>();
		values.put("title", "Elden Ring");
		values.put("code", "ELD-1");
		values.put("players", 4);
		values.put("rating", 9.5);
		values.put("online", true);
		values.put("released", "2022-02-25");
		values.put("pegi", "16");
		values.put("platforms", List.of("PS5", "PC"));
		values.put("website", "https://example.com/elden");
		values.put("dlcOf", "0190d1a8-7a2c-7c4e-9a3b-0b1c2d3e4f50");
		values.put("price", Map.of("amount", 5999, "currency", "EUR"));
		assertThat(validator.validate(values, GAME)).isEmpty();
	}

	@Test
	void reportsEachInvalidValue() {
		Map<String, Object> values = new HashMap<>();
		values.put("code", "bad");
		values.put("players", 11);
		values.put("rating", "nine");
		values.put("online", "yes");
		values.put("released", "25/02/2022");
		values.put("pegi", "21");
		values.put("platforms", List.of("PS5", "XBOX", "PC"));
		values.put("website", "ftp://example.com");
		values.put("dlcOf", "not-a-uuid");
		values.put("price", Map.of("amount", 10, "currency", "XXZ"));
		values.put("unknown", 1);

		assertThat(validator.validate(values, GAME)).containsExactlyInAnyOrder(
				new ValidationError("unknown", "UNKNOWN_ATTRIBUTE"), new ValidationError("title", "REQUIRED"),
				new ValidationError("code", "PATTERN_MISMATCH"), new ValidationError("players", "ABOVE_MAX"),
				new ValidationError("rating", "INVALID_TYPE"), new ValidationError("online", "INVALID_TYPE"),
				new ValidationError("released", "INVALID_DATE"), new ValidationError("pegi", "INVALID_OPTION"),
				new ValidationError("platforms", "TOO_MANY_ITEMS"), new ValidationError("website", "INVALID_URL"),
				new ValidationError("dlcOf", "INVALID_REFERENCE"), new ValidationError("price", "INVALID_CURRENCY"));
	}

	@Test
	void lengthsAndIntegersAreChecked() {
		assertThat(validator.validate(Map.of("title", "x".repeat(21)), GAME))
			.containsExactly(new ValidationError("title", "TOO_LONG"));
		assertThat(validator.validate(Map.of("title", "ok", "players", 2.5), GAME))
			.containsExactly(new ValidationError("players", "INVALID_TYPE"));
		assertThat(validator.validate(Map.of("title", "ok", "players", 0), GAME))
			.containsExactly(new ValidationError("players", "BELOW_MIN"));
	}

	@Test
	void blankAndEmptyValuesCountAsMissing() {
		Map<String, Object> values = new HashMap<>();
		values.put("title", "  ");
		values.put("platforms", List.of());
		values.put("pegi", null);
		assertThat(validator.validate(values, GAME)).containsExactly(new ValidationError("title", "REQUIRED"));
	}

	@Test
	void multiEnumRejectsDuplicatesAndUnknownOptions() {
		assertThat(validator.validate(Map.of("title", "ok", "platforms", List.of("PC", "PC")), GAME))
			.containsExactly(new ValidationError("platforms", "INVALID_OPTION"));
		assertThat(validator.validate(Map.of("title", "ok", "platforms", "PC"), GAME))
			.containsExactly(new ValidationError("platforms", "INVALID_TYPE"));
	}

	/** Sin opciones, la lista es abierta (ADR-139): vale cualquier valor, con su longitud. */
	@Test
	void openListsAcceptAnyValueWithinLength() {
		List<AttributeDef> card = List.of(def("set", AttributeType.ENUM, false, new Rules(null, 10, null, null, null, null)),
				def("pokemon", AttributeType.MULTI_ENUM, false, new Rules(null, 8, null, null, null, 2)));
		assertThat(validator.validate(Map.of("set", "Base Set", "pokemon", List.of("Pikachu", "Zekrom")), card)).isEmpty();
		assertThat(validator.validate(Map.of("set", "Scarlet & Violet", "pokemon", List.of("Pikachu", "Pikachu")), card))
			.containsExactlyInAnyOrder(new ValidationError("set", "TOO_LONG"), new ValidationError("pokemon", "INVALID_OPTION"));
		assertThat(validator.validate(Map.of("pokemon", List.of("Charizard!")), card))
			.containsExactly(new ValidationError("pokemon", "TOO_LONG"));
	}

}
