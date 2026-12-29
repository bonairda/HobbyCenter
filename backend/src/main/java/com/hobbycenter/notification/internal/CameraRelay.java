package com.hobbycenter.notification.internal;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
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
 * espera a que llegue. También pasa la llamada para que los dos se conecten directamente y se vea en vídeo
 * (ADR-362): entonces las imágenes sobran. Con varias instancias, los dos dispositivos tienen que caer en la misma.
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

	/** La pantalla de escanear que espera la cámara, y de qué: con ella el móvil enlazado se abre solo (ADR-364). */
	record CameraVisit(UUID id, String hobby, String section) {
	}

	record CameraStatus(boolean watching, CameraVisit visit) {
	}

	/** Una pantalla que pide el vídeo; {@code sdp} dice cómo llegar a ella. */
	record CameraCall(UUID id, String sdp) {
	}

	/**
	 * @param calls las que esperan respuesta del móvil; cada una se da una vez
	 * @param film alguien espera el vídeo por el servidor (ADR-366)
	 * @param key hace falta una imagen completa
	 * @param lines con cuánta resolución; 0, la que decida el móvil (ADR-371)
	 */
	record CameraWatch(boolean watching, List<CameraCall> calls, boolean film, boolean key, int lines) {

		static final CameraWatch NOBODY = new CameraWatch(false, List.of(), false, false, 0);

		CameraWatch withFilm(CameraFilm.FilmState state) {
			return new CameraWatch(watching || state.wanted(), calls, state.wanted(), state.key(), state.lines());
		}

	}

	private static final class Call {

		private final String sdp;

		private final DeferredResult<ResponseEntity<CameraCall>> answer = new DeferredResult<>(WAIT.toMillis(),
				ResponseEntity.noContent().build());

		private boolean given;

		private Call(String sdp) {
			this.sdp = sdp;
		}

	}

	private static final class Channel {

		private final Deque<DeferredResult<ResponseEntity<byte[]>>> waiting = new ArrayDeque<>();

		private final Map<UUID, Call> calls = new LinkedHashMap<>();

		private long watchedAt;

		private CameraVisit visit;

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

	CameraStatus status(UUID userId) {
		Channel c = channels.get(userId);
		if (c == null) {
			return new CameraStatus(false, null);
		}
		synchronized (c) {
			boolean watched = watched(c);
			return new CameraStatus(watched, watched ? c.visit : null);
		}
	}

	/** La primera imagen que no sea {@code seen}. Al empezar a mirar, o al cambiar de juego, se avisa al móvil. */
	DeferredResult<ResponseEntity<byte[]>> next(UUID userId, long seen, CameraVisit visit) {
		DeferredResult<ResponseEntity<byte[]>> result = new DeferredResult<>(WAIT.toMillis(), ResponseEntity.noContent().build());
		boolean starts;
		DeferredResult<ResponseEntity<byte[]>> dropped = null;
		Channel c = channels.computeIfAbsent(userId, k -> new Channel());
		synchronized (c) {
			boolean idle = !watched(c);
			starts = idle || visit != null && !visit.equals(c.visit);
			if (idle || visit != null) {
				c.visit = visit;
			}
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

	/** @return si alguien la está viendo (si no, el móvil deja de enviar) y quién pide el vídeo */
	CameraWatch put(UUID userId, byte[] jpeg) {
		Channel c = channels.get(userId);
		if (c == null) {
			return CameraWatch.NOBODY;
		}
		List<CameraCall> calls;
		Deque<DeferredResult<ResponseEntity<byte[]>>> ready;
		ResponseEntity<byte[]> frame;
		synchronized (c) {
			if (!watched(c)) {
				return CameraWatch.NOBODY;
			}
			calls = give(c);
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
		return new CameraWatch(true, calls, false, false, 0);
	}

	/** Se ve en vídeo por el servidor: sin imágenes sueltas también hay alguien mirando. */
	CameraWatch filming(UUID userId) {
		Channel c = channels.computeIfAbsent(userId, k -> new Channel());
		synchronized (c) {
			c.watchedAt = clock.getAsLong();
			return new CameraWatch(true, give(c), false, false, 0);
		}
	}

	private static List<CameraCall> give(Channel c) {
		List<CameraCall> calls = c.calls.entrySet()
			.stream()
			.filter(e -> !e.getValue().given)
			.map(e -> new CameraCall(e.getKey(), e.getValue().sdp))
			.toList();
		calls.forEach(call -> c.calls.get(call.id()).given = true);
		return calls;
	}

	/** Una pantalla que ya ve las imágenes pide el vídeo. Espera la respuesta del móvil; si no llega, 204. */
	DeferredResult<ResponseEntity<CameraCall>> call(UUID userId, CameraCall offer) {
		Call call = new Call(offer.sdp());
		Channel c = channels.get(userId);
		if (c == null) {
			call.answer.setResult(ResponseEntity.noContent().build());
			return call.answer;
		}
		synchronized (c) {
			if (c.calls.size() >= MAX_WAITING || c.calls.putIfAbsent(offer.id(), call) != null) {
				call.answer.setResult(ResponseEntity.noContent().build());
				return call.answer;
			}
		}
		call.answer.onCompletion(() -> {
			synchronized (c) {
				c.calls.remove(offer.id(), call);
			}
		});
		return call.answer;
	}

	/** El móvil contesta a esa pantalla. */
	void answer(UUID userId, CameraCall answer) {
		Channel c = channels.get(userId);
		if (c == null) {
			return;
		}
		Call call;
		synchronized (c) {
			call = c.calls.remove(answer.id());
		}
		if (call != null) {
			call.answer.setResult(ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(answer));
		}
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
		return !c.waiting.isEmpty() || !c.calls.isEmpty() || c.watchedAt != 0 && clock.getAsLong() - c.watchedAt < LEASE_MS;
	}

	private static ResponseEntity<byte[]> frame(Channel c) {
		return ResponseEntity.ok()
			.contentType(MediaType.IMAGE_JPEG)
			.cacheControl(CacheControl.noStore())
			.header(FRAME, Long.toString(c.number))
			.body(c.jpeg);
	}

}
