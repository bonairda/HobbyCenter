package com.hobbycenter.notification.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.transaction.support.TransactionTemplate;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.shared.inbox.InboxThreadRead;

/** La burbuja de la campana (ADR-273): cuenta todos los tipos, también a la vez, y baja al leer el chat. */
@IntegrationTest
class BellTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	MockMvc mockMvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	NotificationListeners listeners;

	@Autowired
	TransactionTemplate tx;

	@Autowired
	ApplicationEventPublisher events;

	@Test
	void everyTypeMovesTheBubbleEvenAtOnceAndReadingTheChatLowersIt() throws Exception {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID id = jdbc.sql("SELECT id FROM users WHERE username = :u").param("u", ana.username()).query(UUID.class).single();
		MockHttpServletResponse sse = mockMvc
			.perform(get("/api/v1/me/notifications/stream").header(HttpHeaders.AUTHORIZATION, ana.bearer()))
			.andReturn()
			.getResponse();
		awaitCount(sse, 0);

		// Uno a uno: cada tipo la sube
		int n = 0;
		for (NotificationType type : NotificationType.values()) {
			tx.executeWithoutResult(s -> listeners.notify(id, type, null, Map.of()));
			awaitCount(sse, ++n);
		}

		// Dos a la vez, cada uno sin ver el otro: al final cuentan los dos
		CyclicBarrier both = new CyclicBarrier(2);
		UUID thread = UUID.randomUUID();
		try (var pool = Executors.newFixedThreadPool(2)) {
			List<Future<?>> two = List.of(
					pool.submit(() -> together(both, id, NotificationType.DIRECT_MESSAGE,
							Map.of("conversationId", thread.toString()))),
					pool.submit(() -> together(both, id, NotificationType.NEW_FOLLOWER, Map.of())));
			for (Future<?> f : two) {
				f.get();
			}
		}
		awaitCount(sse, n + 2);

		// Al abrir la conversación, su aviso deja de contar
		tx.executeWithoutResult(s -> events.publishEvent(new InboxThreadRead(id, "DIRECT", thread)));
		awaitCount(sse, n + 1);
	}

	/** ADR-358: lo que se escanea con el móvil llega a la web abierta con la misma cuenta. */
	@Test
	void scanningReachesTheOtherScreensOfTheSamePerson() throws Exception {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID id = jdbc.sql("SELECT id FROM users WHERE username = :u").param("u", ana.username()).query(UUID.class).single();
		MockHttpServletResponse sse = mockMvc
			.perform(get("/api/v1/me/notifications/stream").header(HttpHeaders.AUTHORIZATION, ana.bearer()))
			.andReturn()
			.getResponse();
		awaitCount(sse, 0);
		UUID session = UUID.randomUUID();
		UUID card = UUID.randomUUID();
		tx.executeWithoutResult(s -> events
			.publishEvent(new com.hobbycenter.collection.CollectionEvents.CardsScanned(id, session, "tcg", null, false, card)));
		String expected = "{\"session\":\"" + session + "\",\"hobby\":\"tcg\",\"section\":null,\"added\":false,\"chosen\":\"" + card
				+ "\"}";
		for (int i = 0; i < 100 && !sse.getContentAsString().contains(expected); i++) {
			Thread.sleep(50);
		}
		assertThat(sse.getContentAsString()).contains("event:scan").contains(expected);
	}

	/** ADR-359: el móvil solo envía su cámara mientras alguien de la misma cuenta la mira. */
	@Test
	void theCameraIsOnlySentWhileTheSamePersonWatches() throws Exception {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		LoggedIn bob = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String url = "/api/v1/me/scan-camera/stream";
		byte[] photo = { (byte) 0xff, (byte) 0xd8, 1, 2, 3 };
		MockHttpServletResponse sse = mockMvc
			.perform(get("/api/v1/me/notifications/stream").header(HttpHeaders.AUTHORIZATION, ana.bearer()))
			.andReturn()
			.getResponse();
		assertThat(send(ana, url, photo)).contains("false");
		var watching = mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, ana.bearer())).andReturn();
		for (int i = 0; i < 100 && !sse.getContentAsString().contains("event:camera"); i++) {
			Thread.sleep(50);
		}
		assertThat(sse.getContentAsString()).contains("event:camera");
		// La de otra persona no se mezcla
		assertThat(send(bob, url, photo)).contains("false");
		assertThat(send(ana, url, photo)).contains("true");
		var seen = mockMvc
			.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch(watching))
			.andReturn()
			.getResponse();
		assertThat(seen.getContentAsByteArray()).isEqualTo(photo);
		assertThat(seen.getContentType()).isEqualTo("image/jpeg");
		assertThat(send(ana, url, new byte[] { 1, 2, 3, 4 })).contains("validation");
		assertThat(mockMvc
			.perform(get(url).param("hobby", "../x").header(HttpHeaders.AUTHORIZATION, ana.bearer()))
			.andReturn()
			.getResponse()
			.getStatus()).isEqualTo(400);
	}

	@Test
	void howTheCameraGoesIsLoggedAsPlainText() throws Exception {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(report(ana, "phone", "direct in 140 ms (network granted, web AB_12)")).isEqualTo(204);
		assertThat(report(ana, "phone", "one\\ntwo")).isEqualTo(400);
		assertThat(report(ana, "someone", "direct")).isEqualTo(400);
	}

	private int report(LoggedIn who, String from, String text) throws Exception {
		return mockMvc
			.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.post("/api/v1/me/scan-camera/report")
				.header(HttpHeaders.AUTHORIZATION, who.bearer())
				.contentType("application/json")
				.content("{\"from\":\"%s\",\"text\":\"%s\"}".formatted(from, text)))
			.andReturn()
			.getResponse()
			.getStatus();
	}

	private String send(LoggedIn who, String url, byte[] photo) throws Exception {
		return mockMvc
			.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(url)
				.header(HttpHeaders.AUTHORIZATION, who.bearer())
				.contentType("image/jpeg")
				.content(photo))
			.andReturn()
			.getResponse()
			.getContentAsString();
	}

	private void together(CyclicBarrier both, UUID id, NotificationType type, Map<String, Object> payload) {
		tx.executeWithoutResult(s -> {
			listeners.notify(id, type, null, payload);
			try {
				both.await(10, java.util.concurrent.TimeUnit.SECONDS);
			}
			catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		});
	}

	/** Lo último que ha recibido la pestaña. */
	private static void awaitCount(MockHttpServletResponse sse, int count) throws Exception {
		String last = null;
		for (int i = 0; i < 100; i++) {
			String all = AuthTestSupport.contentOf(sse);
			int at = all.lastIndexOf("{\"count\":");
			last = at < 0 ? null : all.substring(at + 9, all.indexOf('}', at));
			if (String.valueOf(count).equals(last)) {
				return;
			}
			Thread.sleep(100);
		}
		assertThat(last).isEqualTo(String.valueOf(count));
	}

}
