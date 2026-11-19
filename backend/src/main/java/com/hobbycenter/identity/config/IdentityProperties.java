package com.hobbycenter.identity.config;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración de Identity ({@code hobbycenter.identity.*}).
 *
 * @param jwtSecret secreto HS256 (mínimo 32 bytes). Obligatorio en prod vía
 * {@code JWT_SECRET}.
 * @param accessTokenTtl vida del access token (15 min, ADR en 02-arquitectura).
 * @param refreshTokenTtl vida del refresh token (30 días).
 * @param cookieSecure atributo {@code Secure} de la cookie de refresh.
 * @param frontendUrl base de los enlaces de los emails.
 * @param bootstrapAdminEmails emails que reciben SUPER_ADMIN al verificar su cuenta
 * o al arrancar la aplicación.
 * @param deletionGracePeriod tiempo hasta anonimizar una cuenta borrada.
 */
@ConfigurationProperties("hobbycenter.identity")
public record IdentityProperties(String jwtSecret, @DefaultValue("15m") Duration accessTokenTtl,
		@DefaultValue("30d") Duration refreshTokenTtl, @DefaultValue("true") boolean cookieSecure,
		@DefaultValue("http://localhost:4200") String frontendUrl, @DefaultValue List<String> bootstrapAdminEmails,
		@DefaultValue("30d") Duration deletionGracePeriod, @DefaultValue("24h") Duration verifyEmailTtl,
		@DefaultValue("1h") Duration resetPasswordTtl) {

	public IdentityProperties {
		if (jwtSecret == null || jwtSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 32) {
			throw new IllegalStateException("hobbycenter.identity.jwt-secret must have at least 32 bytes");
		}
	}

}
