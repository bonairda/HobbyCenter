package com.hobbycenter.identity.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RequestLimitFilterTests {

	@Test
	void countsEachPersonApartAndStartsAgainEveryMinute() {
		RequestLimitFilter filter = new RequestLimitFilter(2);
		assertThat(filter.allowed("ana", 1)).isTrue();
		assertThat(filter.allowed("ana", 1)).isTrue();
		assertThat(filter.allowed("ana", 1)).isFalse();
		assertThat(filter.allowed("bob", 1)).isTrue();
		assertThat(filter.allowed("ana", 2)).isTrue();
	}

}
