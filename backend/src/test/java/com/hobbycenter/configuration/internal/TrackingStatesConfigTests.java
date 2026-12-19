package com.hobbycenter.configuration.internal;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.hobbycenter.shared.web.ApiException;

/** ADR-169: lo que la administración guarda como estados de un hobby. */
class TrackingStatesConfigTests {

	private static final Set<String> TYPES = Set.of("ANIME", "MANGA");

	private static Map<String, Object> state(String code, Object... extra) {
		Map<String, Object> s = new java.util.HashMap<>(Map.of("code", code, "label", Map.of("es", "Nombre")));
		for (int i = 0; i < extra.length; i += 2) {
			s.put((String) extra[i], extra[i + 1]);
		}
		return s;
	}

	@Test
	void acceptsTypesAndNamesPerType() {
		assertThatCode(() -> TrackingStatesConfig.check(Map.of("states", List.of(
				state("IN_PROGRESS", "labels", Map.of("ANIME", Map.of("es", "Viendo"))),
				state("ON_HOLD", "types", List.of("MANGA")))), TYPES)).doesNotThrowAnyException();
		assertThatCode(() -> TrackingStatesConfig.check(Map.of(), TYPES)).doesNotThrowAnyException();
	}

	@Test
	void refusesWhatWouldBreakTheHobby() {
		assertThatThrownBy(() -> TrackingStatesConfig.check(Map.of("states", List.of()), TYPES))
			.isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> TrackingStatesConfig.check(Map.of("states", List.of(state("A_B"), state("A_B"))), TYPES))
			.isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> TrackingStatesConfig.check(Map.of("states", List.of(state("bad code"))), TYPES))
			.isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> TrackingStatesConfig
			.check(Map.of("states", List.of(state("PLAYING", "types", List.of("GAME")))), TYPES))
			.isInstanceOf(ApiException.class);
		assertThatThrownBy(() -> TrackingStatesConfig
			.check(Map.of("states", List.of(Map.of("code", "DONE", "label", Map.of("en", "Done")))), TYPES))
			.isInstanceOf(ApiException.class);
	}

}
