package com.hobbycenter.notification.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.hobbycenter.identity.UserContacts;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.json.JsonMapper;

/**
 * Aviso de prueba a los dispositivos de una persona (ADR-122): comprueba que los avisos salen de
 * verdad, no solo que están configurados. Va directo, sin la cola ni la bandeja.
 */
@Service
class PushTestService {

	private static final int PER_HOUR = 10;

	private static final String PATH = "/settings/notifications";

	/** @param error motivo del último fallo (null si no hubo) */
	record PushTestResult(@Schema(requiredMode = REQUIRED) int devices, @Schema(requiredMode = REQUIRED) int sent,
			String error) {
	}

	private final DeliveryStore deliveries;

	private final NotificationStore store;

	private final WebPushSender push;

	private final FcmSender fcm;

	private final UserContacts contacts;

	private final RateLimiter limiter;

	private final JsonMapper json;

	PushTestService(DeliveryStore deliveries, NotificationStore store, WebPushSender push, FcmSender fcm,
			UserContacts contacts, RateLimiter limiter, JsonMapper json) {
		this.deliveries = deliveries;
		this.store = store;
		this.push = push;
		this.fcm = fcm;
		this.contacts = contacts;
		this.limiter = limiter;
		this.json = json;
	}

	/** El servidor tiene una cuenta de Firebase válida y el canal está encendido. */
	boolean mobileEnabled() {
		return fcm.enabled() && store.channelEnabled(NotificationStore.MOBILE_PUSH);
	}

	PushTestResult send(UUID userId) {
		if (!limiter.tryAcquire("test-push:" + userId, PER_HOUR, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many test notifications, try later");
		}
		boolean en = contacts.accountContact(userId).map(c -> "en".equals(c.language())).orElse(false);
		String title = en ? "Test notification" : "Aviso de prueba";
		String body = en ? "HobbyCenter notifications work on this device." : "Los avisos de HobbyCenter funcionan en este dispositivo.";
		int devices = 0;
		int sent = 0;
		String error = null;
		if (mobileEnabled()) {
			for (DeliveryStore.MobileDevice device : deliveries.mobileDevices(userId)) {
				devices++;
				try {
					FcmSender.Result result = fcm.send(device.token(), title, body, PATH);
					if (result.ok()) {
						sent++;
					}
					else if (result.gone()) {
						deliveries.deleteDevice(device.id());
						devices--;
					}
					else {
						error = "Firebase: " + result.status();
					}
				}
				catch (IllegalStateException ex) {
					error = ex.getMessage();
				}
			}
		}
		if (push.enabled() && store.channelEnabled(NotificationStore.WEB_PUSH)) {
			byte[] payload = webPayload(title, body);
			for (DeliveryStore.Device device : deliveries.devices(userId)) {
				devices++;
				try {
					WebPushSender.Result result = push.send(device.endpoint(), device.p256dh(), device.auth(), payload);
					if (result.ok()) {
						sent++;
					}
					else if (result.gone()) {
						deliveries.deleteDevice(device.id());
						devices--;
					}
					else {
						error = "Web Push: " + result.status();
					}
				}
				catch (IllegalArgumentException ex) {
					// Claves de la suscripción inválidas: no tiene arreglo
					deliveries.deleteDevice(device.id());
					devices--;
				}
				catch (IllegalStateException ex) {
					error = ex.getMessage();
				}
			}
		}
		return new PushTestResult(devices, sent, error);
	}

	private byte[] webPayload(String title, String body) {
		Map<String, Object> notification = new LinkedHashMap<>();
		notification.put("title", title);
		notification.put("body", body);
		notification.put("icon", "/icons/icon-192x192.png");
		notification.put("data",
				Map.of("onActionClick", Map.of("default", Map.of("operation", "navigateLastFocusedOrOpen", "url", PATH))));
		return json.writeValueAsString(Map.of("notification", notification)).getBytes(StandardCharsets.UTF_8);
	}

}
