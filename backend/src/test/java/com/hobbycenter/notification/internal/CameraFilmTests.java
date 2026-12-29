package com.hobbycenter.notification.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.hobbycenter.notification.internal.CameraFilm.FilmState;

/** El vídeo por el servidor (ADR-366): en orden, y desde una imagen completa. */
class CameraFilmTests {

	private final UUID ana = UUID.randomUUID();

	private final UUID film = UUID.randomUUID();

	private final CameraFilm films = new CameraFilm();

	private FilmState put(UUID film, int n, boolean key) {
		return films.put(ana, film, n, key, new byte[] { (byte) n });
	}

	private static List<Integer> seen(CameraFilm.Viewer viewer) {
		List<byte[]> all = new ArrayList<>();
		viewer.queue.drainTo(all);
		return all.stream().map(b -> (int) b[0]).toList();
	}

	@Test
	void nobodyLooksNobodySends() {
		assertThat(put(film, 0, true)).isEqualTo(new FilmState(false, false, 0));
		var viewer = films.join(ana);
		assertThat(films.state(ana).wanted()).isTrue();
		assertThat(films.state(UUID.randomUUID()).wanted()).isFalse();
		films.leave(ana, viewer);
		assertThat(put(film, 0, true).wanted()).isFalse();
	}

	@Test
	void piecesComeOutInOrder() {
		var viewer = films.join(ana);
		put(film, 0, true);
		put(film, 2, false);
		assertThat(seen(viewer)).containsExactly(0);
		put(film, 1, false);
		assertThat(seen(viewer)).containsExactly(1, 2);
		// Uno repetido no vuelve a salir
		put(film, 1, false);
		assertThat(seen(viewer)).isEmpty();
	}

	@Test
	void whoArrivesLaterWaitsForAWholePicture() {
		films.join(ana);
		assertThat(put(film, 0, true).key()).isFalse();
		var late = films.join(ana);
		assertThat(put(film, 1, false)).isEqualTo(new FilmState(true, true, 0));
		assertThat(seen(late)).isEmpty();
		assertThat(put(film, 2, true).key()).isFalse();
		assertThat(seen(late)).containsExactly(2);
	}

	@Test
	void whoLooksChoosesTheResolution() {
		films.lines(ana, 1080);
		assertThat(films.state(ana).lines()).isZero();
		var viewer = films.join(ana);
		films.lines(ana, 1080);
		assertThat(films.state(ana).lines()).isEqualTo(1080);
		assertThat(put(film, 0, true).lines()).isEqualTo(1080);
		// Lo de una visita no se queda para la siguiente
		films.leave(ana, viewer);
		films.join(ana);
		assertThat(films.state(ana).lines()).isZero();
	}

	@Test
	void aLostPieceOrANewFilmStartsAgain() {
		var viewer = films.join(ana);
		put(film, 0, true);
		for (int n = 2; n < 11; n++) {
			put(film, n, false);
		}
		assertThat(seen(viewer)).containsExactly(0);
		assertThat(put(film, 11, true).key()).isFalse();
		assertThat(seen(viewer)).containsExactly(11);
		UUID other = UUID.randomUUID();
		put(other, 0, true);
		put(film, 12, false);
		put(other, 1, false);
		assertThat(seen(viewer)).containsExactly(0, 1);
	}

	@Test
	void aSlowScreenSkipsInsteadOfPilingUp() {
		var viewer = films.join(ana);
		put(film, 0, true);
		for (int n = 1; n < 100; n++) {
			put(film, n, false);
		}
		assertThat(viewer.queue).hasSizeLessThanOrEqualTo(40);
		assertThat(put(film, 100, false).key()).isTrue();
	}

	@Test
	void onlyAFewScreens() {
		for (int i = 0; i < 5; i++) {
			assertThat(films.join(ana)).isNotNull();
		}
		assertThat(films.join(ana)).isNull();
	}

}
