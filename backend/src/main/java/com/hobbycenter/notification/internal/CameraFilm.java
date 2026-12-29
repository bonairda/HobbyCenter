package com.hobbycenter.notification.internal;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;

/**
 * El vídeo de la cámara del móvil, cuando los dos dispositivos no se pueden conectar directamente (ADR-366). El
 * móvil lo envía a trozos, varios a la vez, y aquí se ordenan y se reparten a quien mira. No se abren ni se
 * guardan: solo están en memoria hasta que salen.
 */
@Component
class CameraFilm {

	static final int MAX_BYTES = 400_000;

	private static final Logger log = LoggerFactory.getLogger(CameraFilm.class);

	/** Sin nada nuevo en este tiempo, el móvil ya no envía. */
	private static final Duration IDLE = Duration.ofSeconds(10);

	/** Trozos sin salir: con más, esa pantalla no da para tanto y se salta hasta la siguiente imagen completa. */
	private static final int MAX_QUEUED = 40;

	/** Trozos adelantados que esperan a uno que falta. */
	private static final int MAX_EARLY = 8;

	private static final int MAX_VIEWERS = 5;

	/**
	 * Quien envía: {@code wanted}, si alguien mira; {@code key}, si hace falta una imagen completa; {@code lines},
	 * con cuánta resolución (0, la que decida el móvil; ADR-371).
	 */
	record FilmState(boolean wanted, boolean key, int lines) {
	}

	private static final FilmState NOBODY = new FilmState(false, false, 0);

	/** Una pantalla que mira. */
	static final class Viewer {

		final BlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();

		private boolean synced;

	}

	private record Piece(byte[] bytes, boolean key) {
	}

	private static final class Channel {

		private final Set<Viewer> viewers = new LinkedHashSet<>();

		private final TreeMap<Long, Piece> early = new TreeMap<>();

		private UUID film;

		private UUID before;

		private long next;

		private int lines;

	}

	private final Map<UUID, Channel> channels = new ConcurrentHashMap<>();

	/** Abre el vídeo; sale según llega, hasta que quien mira se va o el móvil deja de enviar. */
	ResponseBodyEmitter open(UUID userId) {
		ResponseBodyEmitter emitter = new ResponseBodyEmitter(0L);
		Viewer viewer = join(userId);
		if (viewer == null) {
			emitter.complete();
			return emitter;
		}
		Runnable leave = () -> leave(userId, viewer);
		emitter.onCompletion(leave);
		emitter.onError(e -> leave.run());
		Thread.ofVirtual().name("camera-film").start(() -> {
			long started = System.nanoTime();
			long bytes = 0;
			try {
				byte[] piece;
				while ((piece = viewer.queue.poll(IDLE.toSeconds(), TimeUnit.SECONDS)) != null) {
					emitter.send(piece, MediaType.APPLICATION_OCTET_STREAM);
					bytes += piece.length;
				}
				emitter.complete();
			}
			catch (Exception e) {
				// Ha dejado de mirar
				emitter.completeWithError(e);
			}
			finally {
				leave.run();
				long seconds = Math.max(1, (System.nanoTime() - started) / 1_000_000_000);
				log.info("Phone camera through the server: {} s, {} kB/s", seconds, bytes / 1000 / seconds);
			}
		});
		return emitter;
	}

	Viewer join(UUID userId) {
		Viewer viewer = new Viewer();
		boolean[] full = new boolean[1];
		channels.compute(userId, (k, old) -> {
			Channel c = old == null ? new Channel() : old;
			synchronized (c) {
				full[0] = c.viewers.size() >= MAX_VIEWERS || !c.viewers.add(viewer);
			}
			return c;
		});
		return full[0] ? null : viewer;
	}

	void leave(UUID userId, Viewer viewer) {
		channels.computeIfPresent(userId, (k, c) -> {
			synchronized (c) {
				c.viewers.remove(viewer);
				return c.viewers.isEmpty() ? null : c;
			}
		});
	}

	/** Lo que hay que contestar al móvil aunque aún no haya enviado vídeo. */
	FilmState state(UUID userId) {
		Channel c = channels.get(userId);
		if (c == null) {
			return NOBODY;
		}
		synchronized (c) {
			return new FilmState(true, true, c.lines);
		}
	}

	/** La resolución que pide quien mira; con varias pantallas, la última en pedirla. */
	void lines(UUID userId, int lines) {
		Channel c = channels.get(userId);
		if (c != null) {
			synchronized (c) {
				c.lines = lines;
			}
		}
	}

	/**
	 * Un trozo del vídeo {@code film}, el número {@code n}: llegan desordenados.
	 * @param key empieza por una imagen completa, desde la que se puede empezar a ver
	 */
	FilmState put(UUID userId, UUID film, long n, boolean key, byte[] bytes) {
		Channel c = channels.get(userId);
		if (c == null) {
			return NOBODY;
		}
		synchronized (c) {
			if (!film.equals(c.film)) {
				// Uno rezagado del vídeo anterior no lo resucita
				if (film.equals(c.before)) {
					return state(c);
				}
				c.before = c.film;
				c.film = film;
				c.next = key ? n : 0;
				lose(c);
			}
			if (n < c.next) {
				return state(c);
			}
			c.early.put(n, new Piece(bytes, key));
			if (c.early.size() > MAX_EARLY) {
				// El que falta ya no llega: se sigue desde la siguiente imagen completa
				c.early.headMap(n).clear();
				c.viewers.forEach(v -> v.synced = false);
				c.next = c.early.firstKey();
			}
			Piece piece;
			while ((piece = c.early.remove(c.next)) != null) {
				c.next++;
				for (Viewer v : c.viewers) {
					give(v, piece);
				}
			}
			return state(c);
		}
	}

	private static void give(Viewer v, Piece piece) {
		if (v.queue.size() >= MAX_QUEUED) {
			v.queue.clear();
			v.synced = false;
		}
		v.synced |= piece.key();
		if (v.synced) {
			v.queue.add(piece.bytes());
		}
	}

	private static void lose(Channel c) {
		c.early.clear();
		c.viewers.forEach(v -> v.synced = false);
	}

	private static FilmState state(Channel c) {
		return new FilmState(!c.viewers.isEmpty(), c.viewers.stream().anyMatch(v -> !v.synced), c.lines);
	}

}
