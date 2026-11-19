package com.hobbycenter.configuration;

import java.util.Optional;

/** Ajustes globales de la plataforma (system_settings). */
public interface SystemSettings {

	boolean getBoolean(String key, boolean defaultValue);

	/** Valor JSON como objeto Java (Map, List, String, Number, Boolean) o vacío si es null. */
	Optional<Object> get(String key);

	String REGISTRATION_OPEN = "registration.open";

	String ANNOUNCEMENT = "platform.announcement";

}
