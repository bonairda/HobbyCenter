package com.hobbycenter.identity.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;

import org.junit.jupiter.api.Test;

class DeviceNamesTests {

	private static final Locale ES = Locale.forLanguageTag("es");

	@Test
	void browserAndSystem() {
		assertThat(DeviceNames.describe("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/130.0 Safari/537.36", ES))
			.isEqualTo("Chrome en Windows");
		assertThat(DeviceNames.describe("Mozilla/5.0 (Windows NT 10.0) Chrome/130.0 Safari/537.36 Edg/130.0", Locale.ENGLISH))
			.isEqualTo("Edge on Windows");
		assertThat(DeviceNames.describe("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) Version/17.0 Mobile Safari/604.1", ES))
			.isEqualTo("Safari en iOS");
		assertThat(DeviceNames.describe("Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) Chrome/130.0 Mobile Safari/537.36", ES))
			.isEqualTo("App de HobbyCenter en Android");
		assertThat(DeviceNames.describe(null, ES)).isEqualTo("dispositivo desconocido");
	}

}
