package com.hobbycenter.community.internal;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** Convierte lo que escribe el usuario en una consulta de texto completo con prefijos. */
final class SearchText {

	private SearchText() {
	}

	/** {@code "zelda brea"} → {@code "zelda:* & brea:*"}; null si no queda ninguna palabra. */
	static String tsQuery(String text) {
		if (text == null) {
			return null;
		}
		String q = Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
			.filter(w -> !w.isBlank())
			.limit(10)
			.map(w -> w + ":*")
			.collect(Collectors.joining(" & "));
		return q.isEmpty() ? null : q;
	}

}
