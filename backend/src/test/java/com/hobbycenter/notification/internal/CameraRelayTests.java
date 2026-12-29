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
		assertThat(relay.put(ana, new byte[1]).watching()).isFalse();
		var first = relay.next(ana, 0, null);
		assertThat(relay.put(ana, new byte[] { 1 }).watching()).isTrue();
		assertThat(((ResponseEntity<?>) first.getResult()).getBody()).isEqualTo(new byte[] { 1 });
		// Seguir mirando no vuelve a avisar al móvil
		now.addAndGet(1_000);
		var second = relay.next(ana, 1, null);
		assertThat(second.hasResult()).isFalse();
		verify(stream, times(1)).camera(ana);
		relay.put(ana, new byte[] { 2 });
		assertThat(second.hasResult()).isTrue();
		// La que ya hay se da al momento, si es reciente
		assertThat(relay.next(ana, 1, null).hasResult()).isTrue();
		now.addAndGet(5_000);
		assertThat(relay.put(ana, new byte[] { 3 }).watching()).isFalse();
		assertThat(relay.status(ana).watching()).isFalse();
		relay.forget();
		assertThat(relay.next(ana, 2, null).hasResult()).isFalse();
		verify(stream, times(2)).camera(ana);
	}

	@Test
	void thePhoneLearnsWhichScreenIsWaiting() {
		var magic = new CameraRelay.CameraVisit(UUID.randomUUID(), "tcg", "MAGIC");
		relay.next(ana, 0, magic);
		relay.next(ana, 0, magic);
		verify(stream, times(1)).camera(ana);
		assertThat(relay.status(ana)).isEqualTo(new CameraRelay.CameraStatus(true, magic));
		assertThat(relay.status(UUID.randomUUID()).visit()).isNull();
		// Otro juego vuelve a avisar; una pantalla que solo mira no lo borra
		var pokemon = new CameraRelay.CameraVisit(UUID.randomUUID(), "tcg", "POKEMON");
		relay.next(ana, 0, pokemon);
		relay.next(ana, 0, null);
		verify(stream, times(2)).camera(ana);
		assertThat(relay.status(ana).visit()).isEqualTo(pokemon);
	}

	@Test
	void theVideoCallReachesThePhoneOnceAndTheAnswerComesBack() {
		var offer = new CameraRelay.CameraCall(UUID.randomUUID(), "v=0 offer");
		assertThat(((ResponseEntity<?>) relay.call(ana, offer).getResult()).getStatusCode().value()).isEqualTo(204);
		relay.next(ana, 0, null);
		var answer = relay.call(ana, offer);
		assertThat(answer.hasResult()).isFalse();
		assertThat(relay.put(UUID.randomUUID(), new byte[1]).calls()).isEmpty();
		assertThat(relay.put(ana, new byte[1]).calls()).containsExactly(offer);
		assertThat(relay.put(ana, new byte[1]).calls()).isEmpty();
		// La de otra persona no se puede contestar
		relay.answer(UUID.randomUUID(), new CameraRelay.CameraCall(offer.id(), "v=0 no"));
		assertThat(answer.hasResult()).isFalse();
		var reply = new CameraRelay.CameraCall(offer.id(), "v=0 answer");
		relay.answer(ana, reply);
		assertThat(((ResponseEntity<?>) answer.getResult()).getBody()).isEqualTo(reply);
	}

	@Test
	void tooManyWaitingLetsTheOldestGo() {
		var oldest = relay.next(ana, 0, null);
		for (int i = 0; i < 5; i++) {
			relay.next(ana, 0, null);
		}
		assertThat(((ResponseEntity<?>) oldest.getResult()).getStatusCode().value()).isEqualTo(204);
	}

}
