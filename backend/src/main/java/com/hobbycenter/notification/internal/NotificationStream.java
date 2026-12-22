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

	private final ClusterEvents cluster;

	NotificationStream(ClusterEvents cluster, io.micrometer.core.instrument.MeterRegistry meters) {
		this.cluster = cluster;
		meters.gauge("hobbycenter.live.connections", this, NotificationStream::connections);
		cluster.subscribe(CHANNEL, payload -> {
			int sep = payload.indexOf(':');
			if (sep > 0) {
				deliver(UUID.fromString(payload.substring(0, sep)), Long.parseLong(payload.substring(sep + 1)));
			}
		});
	}

	SseEmitter subscribe(UUID userId, long unread) {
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
		send(userId, emitter, unread);
		return emitter;
	}

	/** Publica el nuevo contador para todas las instancias (al confirmar la transacción). */
	void push(UUID userId, long unread) {
		cluster.publish(CHANNEL, userId + ":" + unread);
	}

	/** Envía el contador a las pestañas del usuario conectadas a esta instancia. */
	void deliver(UUID userId, long unread) {
		Set<SseEmitter> mine = emitters.get(userId);
		if (mine != null) {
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
		try {
			emitter.send(SseEmitter.event().name("unread").data("{\"count\":" + unread + "}"));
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
