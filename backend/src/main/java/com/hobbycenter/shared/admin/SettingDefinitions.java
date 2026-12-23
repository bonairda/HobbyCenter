package com.hobbycenter.shared.admin;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Ajustes del sistema que declara cada módulo (ADR-090): tipo, grupo y límites, para que el panel
 * los edite con formularios y el backend los valide. Los usa quien los declara con
 * {@code SystemSettings}.
 */
public interface SettingDefinitions {

	List<SettingDefinition> definitions();

	/** Cómo se edita y valida el valor. */
	enum SettingType {
		/** true / false */
		BOOLEAN,
		/** Entero entre {@code min} y {@code max} */
		INTEGER,
		/** Lista de dominios (se guardan en minúsculas, sin repetir) */
		DOMAIN_LIST,
		/** Un entero entre {@code min} y {@code max} para cada clave de {@code options} */
		INTEGER_MAP,
		/** Una dirección de correo, o vacío */
		EMAIL,
		/** Texto en varios idiomas ({"es", "en"}) de hasta {@code max} caracteres cada uno */
		TEXT_I18N
	}

	/**
	 * @param group grupo del formulario ({@code admin.settings.groups.<group>})
	 * @param options claves de un INTEGER_MAP
	 */
	record SettingDefinition(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) String group,
			@Schema(requiredMode = REQUIRED) SettingType type, Integer min, Integer max, List<String> options,
			@Schema(requiredMode = REQUIRED) int order) {
	}

}
