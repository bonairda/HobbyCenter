package com.hobbycenter.shared.pricing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

class ExchangeRatesTests {

	@Test
	void readsOnlyKnownCurrencies() {
		assertThat(ExchangeRates.parse("""
				<Cube time='2026-12-21'><Cube currency='USD' rate='1.0830'/><Cube currency='JPY' rate='163.5'/>
				<Cube currency='ZAR' rate='19'/><Cube currency='GBP' rate='0'/></Cube>
				""")).isEqualTo(Map.of("USD", 1.083, "JPY", 163.5));
	}

}
