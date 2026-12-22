package com.hobbycenter.integration.internal;

import java.util.List;

import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.SettingDefinitions;

/**
 * Aviso de la puesta en marcha (ADR-238): antes de abrir la web al público hay que mirar qué permite cada
 * fuente de datos (varias son gratis solo sin ánimo de lucro). Se da por hecho a mano, con un ajuste
 * que lee {@link CatalogSetupService}.
 */
@Component
class IntegrationSettingDefinitions implements SettingDefinitions {

	static final String SOURCES_REVIEWED = "integration.sources-reviewed";

	@Override
	public List<SettingDefinition> definitions() {
		return List.of(new SettingDefinition(SOURCES_REVIEWED, "platform", SettingType.BOOLEAN, null, null, null, 20));
	}

}
