package com.hobbycenter.identity.application;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.identity.PersonalDataContributor;

/** Cuentas externas vinculadas en la exportación de datos personales. */
@Component
class OAuthPersonalData implements PersonalDataContributor {

	private final GoogleOAuthService google;

	OAuthPersonalData(GoogleOAuthService google) {
		this.google = google;
	}

	@Override
	public String section() {
		return "linkedAccounts";
	}

	@Override
	public Object export(UUID userId) {
		return google.linkedAccounts(userId);
	}

}
