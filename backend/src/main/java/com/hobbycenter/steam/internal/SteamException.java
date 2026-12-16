package com.hobbycenter.steam.internal;

/** Fallo al hablar con Steam; {@code code} es el que se enseña a la persona. */
class SteamException extends RuntimeException {

	/** La clave del servidor no vale. */
	static final String KEY = "steam-key-invalid";

	/** Los detalles de los juegos no son públicos en su perfil. */
	static final String PRIVATE = "steam-private";

	/** Steam no responde. */
	static final String UNAVAILABLE = "steam-unavailable";

	private final String code;

	SteamException(String code, String message) {
		super(message);
		this.code = code;
	}

	String code() {
		return code;
	}

}
