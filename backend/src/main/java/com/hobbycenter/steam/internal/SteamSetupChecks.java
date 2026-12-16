package com.hobbycenter.steam.internal;

import java.util.List;

import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.SetupChecks;

/** Puesta en marcha (ADR-110): clave de Steam, para que la gente traiga sus juegos (opcional). */
@Component
class SteamSetupChecks implements SetupChecks {

	private final SteamStore store;

	SteamSetupChecks(SteamStore store) {
		this.store = store;
	}

	@Override
	public List<SetupCheck> setupChecks() {
		return List.of(new SetupCheck("steam", Level.OPTIONAL, store.apiKey() != null, "/admin/integrations",
				"integration.manage", 64));
	}

}
