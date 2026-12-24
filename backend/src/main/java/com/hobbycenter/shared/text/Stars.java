package com.hobbycenter.shared.text;

/** Una nota de 1 a 10 como se enseña: hasta cinco estrellas, con medias (ADR-302). */
public final class Stars {

	private Stars() {
	}

	public static String of(int rating) {
		return "★".repeat(rating / 2) + (rating % 2 == 1 ? "½" : "");
	}

}
