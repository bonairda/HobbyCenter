package com.hobbycenter.configuration;

import java.util.Optional;

/** Ajustes globales de la plataforma (system_settings). */
public interface SystemSettings {

	boolean getBoolean(String key, boolean defaultValue);

	/** Valor JSON como objeto Java (Map, List, String, Number, Boolean) o vacío si es null. */
	Optional<Object> get(String key);

	String REGISTRATION_OPEN = "registration.open";

	/** Correo de la página de contacto; vacío = no hay (ADR-261). */
	String CONTACT_EMAIL = "contact.email";

	/** Texto de la página de contacto, por idioma. */
	String CONTACT_TEXT = "contact.text";


}
