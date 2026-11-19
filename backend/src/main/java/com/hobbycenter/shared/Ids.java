package com.hobbycenter.shared;

import java.security.SecureRandom;
import java.util.UUID;

/**
 * Generador de UUID v7 (RFC 9562): ordenables por tiempo, ver
 * Documentacion/02-arquitectura.md. Las entidades JPA usan
 * {@code @UuidGenerator(style = VERSION_7)}; este helper es para SQL directo.
 */
public final class Ids {

	private static final SecureRandom RANDOM = new SecureRandom();

	private Ids() {
	}

	public static UUID newId() {
		long millis = System.currentTimeMillis();
		long randA = RANDOM.nextInt(1 << 12);
		long msb = (millis << 16) | (0x7L << 12) | randA;
		long lsb = (RANDOM.nextLong() & 0x3FFFFFFFFFFFFFFFL) | 0x8000000000000000L;
		return new UUID(msb, lsb);
	}

}
