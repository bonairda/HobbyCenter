package com.hobbycenter.community.internal;

import java.util.regex.Pattern;

/**
 * Lo que alguien tapa con {@code ||…||} en un mensaje (ADR-193). El mensaje lo enseña al tocarlo; los
 * extractos (listas de temas, búsqueda) lo quitan, también si se cortan a la mitad.
 */
final class Spoilers {

	private static final Pattern HIDDEN = Pattern.compile("\\|\\|.+?(\\|\\||$)", Pattern.DOTALL);

	private Spoilers() {
	}

	static String hide(String text) {
		return text == null ? null : HIDDEN.matcher(text).replaceAll("▒▒▒");
	}

}
