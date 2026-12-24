package com.hobbycenter.content.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class ShortMemoryTests {

	private final AtomicInteger calls = new AtomicInteger();

	@Test
	void remembersUntilItExpiresOrIsCleared() {
		ShortMemory<String, Integer> memory = new ShortMemory<>(Duration.ofMinutes(1));
		assertThat(memory.get("a", calls::incrementAndGet)).isEqualTo(1);
		assertThat(memory.get("a", calls::incrementAndGet)).isEqualTo(1);
		assertThat(memory.get("b", calls::incrementAndGet)).isEqualTo(2);
		memory.clear();
		assertThat(memory.get("a", calls::incrementAndGet)).isEqualTo(3);
	}

	@Test
	void withoutDurationItAlwaysAsks() {
		ShortMemory<String, Integer> memory = new ShortMemory<>(Duration.ZERO);
		memory.get("a", calls::incrementAndGet);
		assertThat(memory.get("a", calls::incrementAndGet)).isEqualTo(2);
	}

	/** Mientras uno lo vuelve a pedir, el resto sigue con lo anterior; si falla, lo intenta el siguiente. */
	@Test
	void onlyOneRefreshesAndAFailureDoesNotStick() {
		ShortMemory<String, Integer> memory = new ShortMemory<>(Duration.ofNanos(1));
		memory.get("a", calls::incrementAndGet);
		assertThat(memory.get("a", () -> memory.get("a", () -> 99) + 10)).isEqualTo(11);
		assertThatThrownBy(() -> memory.get("a", () -> {
			throw new IllegalStateException("caída");
		})).isInstanceOf(IllegalStateException.class);
		assertThat(memory.get("a", () -> 5)).isEqualTo(5);
	}

	/** Lo que no merece la pena se calcula cada vez, y deja de recordarse si antes sí lo merecía. */
	@Test
	void keepsOnlyWhatIsWorthIt() {
		ShortMemory<String, Integer> memory = new ShortMemory<>(Duration.ofMinutes(1));
		memory.get("a", calls::incrementAndGet, v -> v > 1);
		assertThat(memory.get("a", calls::incrementAndGet, v -> v > 1)).isEqualTo(2);
		assertThat(memory.get("a", calls::incrementAndGet, v -> v > 1)).isEqualTo(2);
	}

}
