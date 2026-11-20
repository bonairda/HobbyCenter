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

/**
 * Avisos en tiempo real por Server-Sent Events (ADR-044): cada pestaña abierta mantiene
 * un stream y recibe el número de notificaciones sin leer cada vez que cambia. Un
 * comentario cada 25 s mantiene viva la conexión a través de proxies. Pensado para una
 * sola instancia (con varias, haría falta un bus como Redis o Postgres LISTEN/NOTIFY).
 */
@Component
class NotificationStream {

	static final Duration TIMEOUT = Duration.ofMinutes(30);

	/** Máximo de streams abiertos por usuario (pestañas). */
	private static final int MAX_PER_USER = 5;

	private final Map<UUID, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();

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

	/** Envía el nuevo contador a todas las pestañas del usuario. */
	void push(UUID userId, long unread) {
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
