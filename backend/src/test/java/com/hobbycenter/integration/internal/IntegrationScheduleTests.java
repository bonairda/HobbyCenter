package com.hobbycenter.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/** El horario de las integraciones va en hora de España, en invierno y en verano (ADR-343). */
class IntegrationScheduleTests {

	private static final String NIGHTLY = "0 0 23 * * *";

	@Test
	void startsAtElevenInWinterAndInSummer() {
		Instant winter = Instant.parse("2026-12-26T22:00:00Z");
		assertThat(IntegrationScheduler.isDue(NIGHTLY, winter.minusSeconds(3600), winter.minusSeconds(1))).isFalse();
		assertThat(IntegrationScheduler.isDue(NIGHTLY, winter.minusSeconds(3600), winter)).isTrue();
		Instant summer = Instant.parse("2027-07-10T21:00:00Z");
		assertThat(IntegrationScheduler.isDue(NIGHTLY, summer.minusSeconds(3600), summer.minusSeconds(1))).isFalse();
		assertThat(IntegrationScheduler.isDue(NIGHTLY, summer.minusSeconds(3600), summer)).isTrue();
	}

	@Test
	void theWeekdayIsTheSpanishOne() {
		// Martes 29 de diciembre a las 23:00
		Instant tuesday = Instant.parse("2026-12-29T22:00:00Z");
		assertThat(IntegrationScheduler.isDue("0 0 23 * * TUE", null, tuesday)).isTrue();
		assertThat(IntegrationScheduler.isDue("0 0 23 * * WED", null, tuesday)).isFalse();
	}

	@Test
	void theFirstRunIsNotSkippedWhenTheCheckArrivesLate() {
		Instant eleven = Instant.parse("2026-12-26T22:00:00Z");
		assertThat(IntegrationScheduler.isDue(NIGHTLY, null, eleven.plusSeconds(90))).isTrue();
		assertThat(IntegrationScheduler.isDue(NIGHTLY, null, eleven.plusSeconds(3600))).isFalse();
		assertThat(IntegrationScheduler.isDue(NIGHTLY, eleven.plusSeconds(5), eleven.plusSeconds(90))).isFalse();
	}

	@Test
	void anInvalidScheduleNeverStarts() {
		assertThat(IntegrationScheduler.isDue("cada noche", null, Instant.parse("2026-12-26T22:00:00Z"))).isFalse();
	}

}
