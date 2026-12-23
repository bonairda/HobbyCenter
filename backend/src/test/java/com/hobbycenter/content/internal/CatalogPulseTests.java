package com.hobbycenter.content.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.hobbycenter.configuration.HobbyCatalog;

class CatalogPulseTests {

	private final JdbcClient jdbc = mock(JdbcClient.class, RETURNS_DEEP_STUBS);

	private final CatalogPulse pulse = new CatalogPulse(jdbc, mock(HobbyCatalog.class));

	@Test
	void worksOnlyWhenSomethingChangedOrWasLeft() {
		AtomicInteger runs = new AtomicInteger();
		// Primera pasada: deja trabajo hecho, así que se vuelve a mirar; luego ya está al día
		Deque<Integer> results = new ArrayDeque<>(List.of(5, 0, 0));
		changes(10);
		for (int i = 0; i < 4; i++) {
			pulse.ifChanged("job", () -> {
				runs.incrementAndGet();
				return results.pop();
			});
		}
		assertThat(runs).hasValue(2);

		changes(11);
		pulse.ifChanged("job", () -> {
			runs.incrementAndGet();
			return results.pop();
		});
		assertThat(runs).hasValue(3);
	}

	private void changes(long n) {
		when(jdbc.sql(anyString()).query(Long.class).single()).thenReturn(n);
	}

}
