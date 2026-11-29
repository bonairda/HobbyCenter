package com.hobbycenter.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

/** Códigos TOTP con los vectores de prueba del RFC 6238 (HMAC-SHA1, últimos 6 dígitos). */
class TotpTests {

	private static final String SECRET = Totp.base32("12345678901234567890".getBytes(StandardCharsets.US_ASCII));

	@Test
	void rfc6238Vectors() {
		assertThat(SECRET).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
		assertThat(Totp.code(SECRET, Totp.step(59))).isEqualTo("287082");
		assertThat(Totp.code(SECRET, Totp.step(1111111109))).isEqualTo("081804");
		assertThat(Totp.code(SECRET, Totp.step(1234567890))).isEqualTo("005924");
		assertThat(Totp.code(SECRET, Totp.step(2000000000))).isEqualTo("279037");
	}

	@Test
	void verifyAcceptsOneStepOfDriftButNeverTheSameStepTwice() {
		long now = 1234567890;
		long step = Totp.step(now);
		assertThat(Totp.verify(SECRET, Totp.code(SECRET, step - 1), now, 0)).hasValue(step - 1);
		assertThat(Totp.verify(SECRET, Totp.code(SECRET, step + 1), now, 0)).hasValue(step + 1);
		assertThat(Totp.verify(SECRET, Totp.code(SECRET, step + 2), now, 0)).isEmpty();
		assertThat(Totp.verify(SECRET, Totp.code(SECRET, step), now, step)).isEmpty();
		assertThat(Totp.verify(SECRET, "12 34 5", now, 0)).isEmpty();
		assertThat(Totp.verify(SECRET, null, now, 0)).isEmpty();
	}

	@Test
	void newSecretsRoundTripAndUriHasIssuer() {
		String secret = Totp.newSecret();
		assertThat(secret).hasSize(32).matches("[A-Z2-7]+");
		assertThat(Totp.base32(Totp.unbase32(secret))).isEqualTo(secret);
		assertThat(Totp.uri(secret, "ana@example.com")).startsWith("otpauth://totp/HobbyCenter%3Aana%40example.com?secret=")
			.contains("issuer=HobbyCenter");
	}

}
