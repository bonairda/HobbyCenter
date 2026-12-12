package com.hobbycenter.ai.internal;

import java.util.List;

import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.SetupChecks;

/** Puesta en marcha (ADR-110): clave del proveedor de IA (opcional, solo para Premium). */
@Component
class AiSetupChecks implements SetupChecks {

	private final AiSettingsStore settings;

	AiSetupChecks(AiSettingsStore settings) {
		this.settings = settings;
	}

	@Override
	public List<SetupCheck> setupChecks() {
		byte[] key = settings.load().apiKey();
		return List.of(new SetupCheck("ai", Level.OPTIONAL, key != null && key.length > 0, "/admin/ai", "ai.manage", 63));
	}

}
