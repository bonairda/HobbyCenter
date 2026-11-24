package com.hobbycenter.notification.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param frontendUrl base de los enlaces de los emails y avisos push
 * @param vapid claves VAPID de Web Push (Base64url: clave pública sin comprimir de 65
 * bytes y escalar privado de 32); sin ellas el canal WEB_PUSH queda desactivado
 * @param maxAttempts intentos de entrega antes de darla por fallida
 * @param fcm avisos push a la app móvil
 */
@ConfigurationProperties("hobbycenter.notification")
record NotificationProperties(@DefaultValue("http://localhost:4200") String frontendUrl, @DefaultValue Vapid vapid,
		@DefaultValue("5") int maxAttempts, @DefaultValue Fcm fcm) {

	/**
	 * Firebase Cloud Messaging para la app móvil (ADR-058).
	 * @param serviceAccount JSON de la cuenta de servicio de Firebase (o en Base64); sin ella
	 * el canal MOBILE_PUSH no envía
	 * @param apiUrl base de la API de FCM (sustituible en tests)
	 */
	record Fcm(String serviceAccount, @DefaultValue("https://fcm.googleapis.com") String apiUrl) {
	}


	record Vapid(String publicKey, String privateKey, @DefaultValue("mailto:soporte@hobbycenter.app") String subject) {

		boolean configured() {
			return publicKey != null && !publicKey.isBlank() && privateKey != null && !privateKey.isBlank();
		}

	}

}
