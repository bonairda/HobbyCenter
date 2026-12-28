package com.hobbycenter.notification.internal;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.hobbycenter.shared.cluster.ClusterEvents;

/**
 * Avisos en tiempo real por Server-Sent Events (ADR-044): cada pestaña abierta mantiene
 * un stream y recibe el número de notificaciones sin leer cada vez que cambia. Un
 * comentario cada 25 s mantiene viva la conexión a través de proxies. Con varias instancias,
 * el nuevo contador se publica con {@link ClusterEvents} (Postgres LISTEN/NOTIFY) y cada
 * instancia lo envía a las pestañas conectadas a ella (ADR-054).
 */
@Component
class NotificationStream {

	static final Duration TIMEOUT = Duration.ofMinutes(30);

	/** Máximo de streams abiertos por usuario (pestañas). */
	private static final int MAX_PER_USER = 5;

	private final Map<UUID, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();

	static final String CHANNEL = "hc_unread";

	private static final String CHAT = "chat";

	private static final String UNREAD = "unread";

	private static final String SCAN = "scan:";

	private static final String CAMERA = "camera";

	private final ClusterEvents cluster;

	private final NotificationStore store;

	NotificationStream(ClusterEvents cluster, NotificationStore store, io.micrometer.core.instrument.MeterRegistry meters) {
		this.cluster = cluster;
		this.store = store;
		meters.gauge("hobbycenter.live.connections", this, NotificationStream::connections);
		cluster.subscribe(CHANNEL, payload -> {
			int sep = payload.indexOf(':');
			if (sep > 0) {
				UUID userId = UUID.fromString(payload.substring(0, sep));
				String what = payload.substring(sep + 1);
				if (CHAT.equals(what)) {
					deliver(userId, CHAT);
				}
				else if (CAMERA.equals(what)) {
					deliver(userId, CAMERA);
				}
				else if (what.startsWith(SCAN)) {
					deliverScan(userId, what.substring(SCAN.length()));
				}
				else {
					deliver(userId);
				}
			}
		});
	}

	SseEmitter subscribe(UUID userId) {
		SseEmitter emitter = new SseEmitter(TIMEOUT.toMillis());
		Set<SseEmitter> mine = emitters.computeIfAbsent(userId, k -> new CopyOnWriteArraySet<>());
		while (mine.size() >= MAX_PER_USER) {
			SseEmitter oldest = mine.iterator().next();
			mine.remove(oldest);
			oldest.complete();
		}
		mine.add(emitter);
		Runnable remove = () -> remove(userId, emitter);
		emitter.onCompletion(remove);
		emitter.onTimeout(remove);
		emitter.onError(e -> remove.run());
		// Se cuenta ya apuntado: lo que llegue entre medias no se pierde
		send(userId, emitter, store.unreadCount(userId));
		return emitter;
	}

	/**
	 * Su contador ha cambiado: se avisa a todas las instancias al confirmar la transacción. Se cuenta al
	 * entregarlo, no aquí: dos avisos a la vez no se verían el uno al otro y la burbuja se quedaría corta
	 * (ADR-273).
	 */
	void push(UUID userId) {
		cluster.publish(CHANNEL, userId + ":" + UNREAD);
	}

	/**
	 * Algo nuevo en su bandeja de mensajes: la web vuelve a contar los chats sin leer. Va aparte de los
	 * avisos, así la burbuja sale aunque la persona los tenga desactivados (ADR-225).
	 */
	void chat(UUID userId) {
		cluster.publish(CHANNEL, userId + ":" + CHAT);
	}

	/** Lo que se está escaneando con otro dispositivo (ADR-358). @param json tanda, hobby y juego */
	void scan(UUID userId, String json) {
		cluster.publish(CHANNEL, userId + ":" + SCAN + json);
	}

	/** Alguien ha abierto la vista de su cámara: el móvil empieza a enviarla (ADR-359). */
	void camera(UUID userId) {
		cluster.publish(CHANNEL, userId + ":" + CAMERA);
	}

	private void deliverScan(UUID userId, String json) {
		Set<SseEmitter> mine = emitters.get(userId);
		if (mine != null) {
			mine.forEach(e -> send(userId, e, SseEmitter.event().name("scan").data(json)));
		}
	}

	private void deliver(UUID userId, String event) {
		Set<SseEmitter> mine = emitters.get(userId);
		if (mine != null) {
			mine.forEach(e -> send(userId, e, SseEmitter.event().name(event).data("{}")));
		}
	}

	/** Envía el contador a las pestañas del usuario conectadas a esta instancia. */
	private void deliver(UUID userId) {
		Set<SseEmitter> mine = emitters.get(userId);
		if (mine != null) {
			long unread = store.unreadCount(userId);
			mine.forEach(e -> send(userId, e, unread));
		}
	}

	int connections() {
		return emitters.values().stream().mapToInt(Set::size).sum();
	}

	@Scheduled(fixedDelay = 25_000, initialDelay = 25_000)
	void heartbeat() {
		emitters.forEach((userId, mine) -> mine.forEach(e -> {
			try {
				e.send(SseEmitter.event().comment("ping"));
			}
			catch (IOException | IllegalStateException ex) {
				remove(userId, e);
			}
		}));
	}

	private void send(UUID userId, SseEmitter emitter, long unread) {
		send(userId, emitter, SseEmitter.event().name("unread").data("{\"count\":" + unread + "}"));
	}

	private void send(UUID userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
		try {
			emitter.send(event);
		}
		catch (IOException | IllegalStateException ex) {
			remove(userId, emitter);
		}
	}

	private void remove(UUID userId, SseEmitter emitter) {
		emitters.computeIfPresent(userId, (k, set) -> {
			set.remove(emitter);
			return set.isEmpty() ? null : set;
		});
	}

}
