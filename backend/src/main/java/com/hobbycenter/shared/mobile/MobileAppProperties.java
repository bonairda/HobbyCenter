package com.hobbycenter.shared.mobile;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * App móvil (ADR-058).
 * @param androidPackage id de la app Android (applicationId)
 * @param androidCertSha256 huellas SHA-256 de los certificados que firman la app (la de
 * subida y la de Google Play); sin ellas Android no verifica los enlaces y los abre en el
 * navegador
 */
@ConfigurationProperties("hobbycenter.mobile")
public record MobileAppProperties(@DefaultValue("app.hobbycenter") String androidPackage,
		@DefaultValue List<String> androidCertSha256) {
}
