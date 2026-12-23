package com.hobbycenter.configuration.internal;

import java.util.List;

import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.SystemSettings;
import com.hobbycenter.shared.admin.SetupChecks;

/** Falta poner el correo de contacto (ADR-261). */
@Component
class ConfigurationSetupChecks implements SetupChecks {

	private final SystemSettings settings;

	ConfigurationSetupChecks(SystemSettings settings) {
		this.settings = settings;
	}

	@Override
	public List<SetupCheck> setupChecks() {
		boolean done = settings.get(SystemSettings.CONTACT_EMAIL).filter(e -> !e.toString().isBlank()).isPresent();
		return List.of(new SetupCheck("contact", Level.RECOMMENDED, done, "/admin/settings", "config.read", 45));
	}

}
