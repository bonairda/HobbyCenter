package com.hobbycenter.configuration.internal;

import java.util.List;

import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.SystemSettings;
import com.hobbycenter.shared.admin.SettingDefinitions;

/** Ajustes de la plataforma (ADR-090). */
@Component
class ConfigurationSettingDefinitions implements SettingDefinitions {

	@Override
	public List<SettingDefinition> definitions() {
		return List.of(new SettingDefinition(SystemSettings.REGISTRATION_OPEN, "platform", SettingType.BOOLEAN, null,
				null, null, 10));
	}

}
