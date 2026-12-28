package com.hobbycenter.notification.internal;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.async.DeferredResult;

/**
 * Lo que ve la cámara del móvil, en otra pantalla de la misma cuenta (ADR-359). Solo pasa por la memoria:
 * se tiene la última imagen, mientras alguien mira, y no se guarda nada. Quien mira pide la siguiente y
 * espera a que llegue. Con varias instancias, los dos dispositivos tienen que caer en la misma.
 */
@Component
class CameraRelay {

	static final int MAX_BYTES = 200_000;

	static final String FRAME = "X-Frame";

	/** Más que eso sin que llegue nada: 204, y quien mira vuelve a preguntar. */
	private static final Duration WAIT = Duration.ofSeconds(15);

	/** Lo que puede tardar en pedir la siguiente sin que se dé por ido. */
	private static final long LEASE_MS = 4_000;

	/** Una imagen más vieja ya no es lo que se está viendo. */
	private static final long FRESH_MS = 2_000;

	private static final int MAX_WAITING = 5;

	private static final class Channel {

		private final Deque<DeferredResult<ResponseEntity<byte[]>>> waiting = new ArrayDeque<>();

		private long watchedAt;

		private byte[] jpeg;

		private long number;

		private long at;

	}

	private final Map<UUID, Channel> channels = new ConcurrentHashMap<>();

	private final AtomicLong numbers = new AtomicLong();

	private final NotificationStream stream;

	private final LongSupplier clock;

	@Autowired
	CameraRelay(NotificationStream stream) {
		this(stream, () -> System.nanoTime() / 1_000_000);
	}

	CameraRelay(NotificationStream stream, LongSupplier clock) {
		this.stream = stream;
		this.clock = clock;
	}

	boolean watched(UUID userId) {
		Channel c = channels.get(userId);
		if (c == null) {
			return false;
		}
		synchronized (c) {
			return watched(c);
		}
	}

	/** La primera imagen que no sea {@code seen}. Al empezar a mirar se avisa al móvil. */
	DeferredResult<ResponseEntity<byte[]>> next(UUID userId, long seen) {
		DeferredResult<ResponseEntity<byte[]>> result = new DeferredResult<>(WAIT.toMillis(), ResponseEntity.noContent().build());
		boolean starts;
		DeferredResult<ResponseEntity<byte[]>> dropped = null;
		Channel c = channels.computeIfAbsent(userId, k -> new Channel());
		synchronized (c) {
			starts = !watched(c);
			c.watchedAt = clock.getAsLong();
			if (c.jpeg != null && c.number != seen && clock.getAsLong() - c.at < FRESH_MS) {
				result.setResult(frame(c));
			}
			else {
				if (c.waiting.size() >= MAX_WAITING) {
					dropped = c.waiting.poll();
				}
				c.waiting.add(result);
			}
		}
		if (dropped != null) {
			dropped.setResult(ResponseEntity.noContent().build());
		}
		result.onCompletion(() -> {
			synchronized (c) {
				c.waiting.remove(result);
			}
		});
		if (starts) {
			stream.camera(userId);
		}
		return result;
	}

	/** @return si alguien la está viendo: si no, el móvil deja de enviar */
	boolean put(UUID userId, byte[] jpeg) {
		Channel c = channels.get(userId);
		if (c == null) {
			return false;
		}
		Deque<DeferredResult<ResponseEntity<byte[]>>> ready;
		ResponseEntity<byte[]> frame;
		synchronized (c) {
			if (!watched(c)) {
				return false;
			}
			c.jpeg = jpeg;
			c.number = numbers.incrementAndGet();
			c.at = clock.getAsLong();
			// Quien esperaba tiene desde ahora su margen para pedir la siguiente
			if (!c.waiting.isEmpty()) {
				c.watchedAt = c.at;
			}
			ready = new ArrayDeque<>(c.waiting);
			c.waiting.clear();
			frame = frame(c);
		}
		ready.forEach(r -> r.setResult(frame));
		return true;
	}

	/** Las de quien ya no mira se sueltan. */
	@Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
	void forget() {
		channels.forEach((userId, seen) -> channels.computeIfPresent(userId, (k, c) -> {
			synchronized (c) {
				return watched(c) ? c : null;
			}
		}));
	}

	private boolean watched(Channel c) {
		return !c.waiting.isEmpty() || c.watchedAt != 0 && clock.getAsLong() - c.watchedAt < LEASE_MS;
	}

	private static ResponseEntity<byte[]> frame(Channel c) {
		return ResponseEntity.ok()
			.contentType(MediaType.IMAGE_JPEG)
			.cacheControl(CacheControl.noStore())
			.header(FRAME, Long.toString(c.number))
			.body(c.jpeg);
	}

}
