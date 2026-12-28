package com.hobbycenter.notification.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

/** La cámara en otra pantalla (ADR-359): se deja de enviar cuando nadie mira. */
class CameraRelayTests {

	private final UUID ana = UUID.randomUUID();

	private final AtomicLong now = new AtomicLong(1_000);

	private final NotificationStream stream = mock(NotificationStream.class);

	private final CameraRelay relay = new CameraRelay(stream, now::get);

	@Test
	void stopsWhenNobodyAsksForTheNextOne() {
		assertThat(relay.put(ana, new byte[1])).isFalse();
		var first = relay.next(ana, 0);
		assertThat(relay.put(ana, new byte[] { 1 })).isTrue();
		assertThat(((ResponseEntity<?>) first.getResult()).getBody()).isEqualTo(new byte[] { 1 });
		// Seguir mirando no vuelve a avisar al móvil
		now.addAndGet(1_000);
		var second = relay.next(ana, 1);
		assertThat(second.hasResult()).isFalse();
		verify(stream, times(1)).camera(ana);
		relay.put(ana, new byte[] { 2 });
		assertThat(second.hasResult()).isTrue();
		// La que ya hay se da al momento, si es reciente
		assertThat(relay.next(ana, 1).hasResult()).isTrue();
		now.addAndGet(5_000);
		assertThat(relay.put(ana, new byte[] { 3 })).isFalse();
		assertThat(relay.watched(ana)).isFalse();
		relay.forget();
		assertThat(relay.next(ana, 2).hasResult()).isFalse();
		verify(stream, times(2)).camera(ana);
	}

	@Test
	void tooManyWaitingLetsTheOldestGo() {
		var oldest = relay.next(ana, 0);
		for (int i = 0; i < 5; i++) {
			relay.next(ana, 0);
		}
		assertThat(((ResponseEntity<?>) oldest.getResult()).getStatusCode().value()).isEqualTo(204);
	}

}
