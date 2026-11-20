package com.hobbycenter.notification.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param frontendUrl base de los enlaces de los emails y avisos push
 * @param vapid claves VAPID de Web Push (Base64url: clave pública sin comprimir de 65
 * bytes y escalar privado de 32); sin ellas el canal WEB_PUSH queda desactivado
 * @param maxAttempts intentos de entrega antes de darla por fallida
 */
@ConfigurationProperties("hobbycenter.notification")
record NotificationProperties(@DefaultValue("http://localhost:4200") String frontendUrl, @DefaultValue Vapid vapid,
		@DefaultValue("5") int maxAttempts) {

	record Vapid(String publicKey, String privateKey, @DefaultValue("mailto:soporte@hobbycenter.app") String subject) {

		boolean configured() {
			return publicKey != null && !publicKey.isBlank() && privateKey != null && !privateKey.isBlank();
		}

	}

}
