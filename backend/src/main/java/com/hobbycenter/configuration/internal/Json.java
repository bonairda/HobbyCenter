package com.hobbycenter.configuration.internal;

import java.util.Map;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Conversión JSON para columnas leídas con SQL directo. */
final class Json {

	static final JsonMapper MAPPER = JsonMapper.builder().build();

	private Json() {
	}

	static Map<String, String> toStringMap(String json) {
		return json == null ? Map.of() : MAPPER.readValue(json, new TypeReference<Map<String, String>>() {
		});
	}

	static Object toObject(String json) {
		return json == null ? null : MAPPER.readValue(json, Object.class);
	}

	static String write(Object value) {
		return MAPPER.writeValueAsString(value);
	}

}
