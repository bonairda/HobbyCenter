package com.hobbycenter.identity.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Login con Google (OpenID Connect, ADR-046). Sin {@code client-id} y
 * {@code client-secret} el proveedor no se ofrece. Las URLs se pueden cambiar para los
 * tests (servidor OIDC falso).
 */
@ConfigurationProperties("hobbycenter.oauth")
public record OAuthProperties(@DefaultValue Google google) {

	/**
	 * @param redirectUri por defecto {@code <frontend-url>/api/v1/auth/oauth/google/callback}
	 * (el proxy de la web lo pasa al backend)
	 */
	public record Google(String clientId, String clientSecret,
			@DefaultValue("https://accounts.google.com/o/oauth2/v2/auth") String authorizationUri,
			@DefaultValue("https://oauth2.googleapis.com/token") String tokenUri,
			@DefaultValue("https://www.googleapis.com/oauth2/v3/certs") String jwkSetUri,
			@DefaultValue("https://accounts.google.com") String issuer, String redirectUri) {

		public boolean configured() {
			return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
		}

	}

}
