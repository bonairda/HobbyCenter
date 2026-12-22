package com.hobbycenter.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/** Ideas con votos, conversación privada con el equipo y quién puede ver qué (ADR-122). */
@IntegrationTest
class SupportTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	LoggedIn ana;

	LoggedIn bob;

	LoggedIn admin;

	@BeforeEach
	void setUp() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		ana = auth.registerVerifyAndLogin();
		bob = auth.registerVerifyAndLogin();
		admin = auth.admin(jdbc);
	}

	@Test
	void ideasArePublishedWhenReviewedAndVoted() {
		String id = create(ana, "FEATURE", "Modo oscuro por hobby");
		// Nueva: solo su autor y el equipo
		assertThat(send(ana, "GET", "/api/v1/support/tickets/" + id, null)).hasStatusOk();
		assertThat(send(bob, "GET", "/api/v1/support/tickets/" + id, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(bob, "PUT", "/api/v1/support/tickets/" + id + "/vote", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(idea(bob, id)).isEmpty();

		assertThat(send(bob, "PATCH", "/api/v1/admin/support/tickets/" + id, "{\"status\":\"PLANNED\"}"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "PATCH", "/api/v1/admin/support/tickets/" + id,
				"{\"status\":\"PLANNED\",\"note\":\"Para la próxima versión\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "PUT", "/api/v1/support/tickets/" + id + "/vote", null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "PUT", "/api/v1/support/tickets/" + id + "/vote", null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(idea(bob, id)).contains("\"votes\":1").contains("\"voted\":true").contains("Para la próxima");

		// Lo que se hablan su autora y el equipo no se publica
		assertThat(send(admin, "POST", "/api/v1/admin/support/tickets/" + id + "/messages", "{\"body\":\"¿Con qué color?\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "GET", "/api/v1/support/tickets/" + id, null)).bodyJson()
			.extractingPath("$.messages.length()")
			.isEqualTo(0);
		assertThat(send(bob, "POST", "/api/v1/support/tickets/" + id + "/messages", "{\"body\":\"Hola\"}"))
			.hasStatus(HttpStatus.NOT_FOUND);

		// Hecha: se avisa también a quien la votó, y ya no admite votos nuevos
		assertThat(send(admin, "PATCH", "/api/v1/admin/support/tickets/" + id, "{\"status\":\"DONE\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		awaitNotification(bob, "SUPPORT_STATUS");
		assertThat(send(ana, "PUT", "/api/v1/support/tickets/" + id + "/vote", null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
	}

	@Test
	void helpIsAPrivateConversation() {
		String id = create(ana, "BUG", "La app se cierra");
		awaitNotification(admin, "SUPPORT_NEW");
		assertThat(send(bob, "GET", "/api/v1/support/tickets/" + id, null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(bob, "GET", "/api/v1/admin/support/tickets/" + id, null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "GET", "/api/v1/admin/support/tickets/" + id, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.author").isEqualTo(ana.username());
			assertThat(json).extractingPath("$.context.page").isEqualTo("/h/gaming");
			assertThat(json).extractingPath("$.awaitingStaff").isEqualTo(true);
		});
		// Lo privado no se puede convertir en una idea pública
		assertThat(send(admin, "PATCH", "/api/v1/admin/support/tickets/" + id, "{\"kind\":\"FEATURE\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

		assertThat(send(admin, "POST", "/api/v1/admin/support/tickets/" + id + "/messages", "{\"body\":\"¿Qué móvil tienes?\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		awaitNotification(ana, "SUPPORT_REPLY");
		assertThat(send(ana, "GET", "/api/v1/me/inbox?source=SUPPORT", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].route").isEqualTo("/support/" + id);
			assertThat(json).extractingPath("$[0].unread").isEqualTo(true);
		});
		// Quien pregunta no ve el nombre de quien atiende
		assertThat(send(ana, "GET", "/api/v1/support/tickets/" + id, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.ticket.status").isEqualTo("REVIEWING");
			assertThat(json).extractingPath("$.messages[0].staff").isEqualTo(true);
			assertThat(json).extractingPath("$.messages[0].author").isNull();
		});

		assertThat(send(ana, "POST", "/api/v1/support/tickets/" + id + "/solve", null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(status(id)).isEqualTo("DONE");
		awaitNotification(admin, "SUPPORT_CLOSED");
		assertThat(thread(admin, id)).contains("\"unread\":true").contains("/admin/support/" + id).contains("Solved");
		// Cerrada ya no se escribe, ni su autora ni el equipo; si el equipo la reabre, sí
		String again = "{\"body\":\"Ha vuelto a pasar\"}";
		assertThat(send(ana, "POST", "/api/v1/support/tickets/" + id + "/messages", again))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(admin, "POST", "/api/v1/admin/support/tickets/" + id + "/messages", again))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(admin, "PATCH", "/api/v1/admin/support/tickets/" + id, "{\"status\":\"REVIEWING\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "POST", "/api/v1/support/tickets/" + id + "/messages", again)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(admin, "GET", "/api/v1/admin/support/tickets?kind=BUG&q=se cierra", null)).bodyJson()
			.extractingPath("$.content[?(@.ticket.id == '" + id + "')].awaitingStaff")
			.asArray()
			.containsExactly(true);
	}

	@Test
	void theChatBubbleShowsEvenWithNotificationsOff() {
		assertThat(send(ana, "PUT", "/api/v1/me/notification-preferences", """
				[{"type":"SUPPORT_STATUS","inApp":false,"email":false,"push":false},
				 {"type":"SUPPORT_REPLY","inApp":false,"email":false,"push":false}]
				""")).hasStatusOk();
		String id = create(ana, "HELP", "No me llega el correo");
		// Lo que se abre, para el equipo; a su autora aún no le ha contestado nadie
		assertThat(thread(admin, id)).contains("\"unread\":true").contains("Lo explico aquí");
		assertThat(thread(ana, id)).isEmpty();
		send(admin, "POST", "/api/v1/admin/support/tickets/" + id + "/messages", "{\"body\":\"Lo miro\"}");
		assertThat(thread(ana, id)).contains("\"unread\":true").contains("Lo miro");
		assertThat(thread(admin, id)).contains("\"unread\":false");
		assertThat(send(ana, "PUT", "/api/v1/me/inbox/read", "{\"source\":\"SUPPORT\",\"threadId\":\"" + id + "\"}"))
			.hasStatus2xxSuccessful();
		assertThat(thread(ana, id)).contains("\"unread\":false");
		// Al cerrarla vuelve a salir, con el motivo
		send(admin, "PATCH", "/api/v1/admin/support/tickets/" + id, "{\"status\":\"DONE\",\"note\":\"Era el filtro\"}");
		assertThat(thread(ana, id)).contains("\"unread\":true").contains("Solved: Era el filtro");
		assertThat(thread(bob, id)).isEmpty();
	}

	@Test
	void imagesMustBeOwnAndRequestsAreLimited() {
		assertThat(send(ana, "POST", "/api/v1/support/tickets", """
				{"kind":"BUG","title":"Con captura","body":"x","imageIds":["01900000-0000-7000-8000-000000000001"]}
				""")).hasStatus(HttpStatus.BAD_REQUEST);
		// El límite de una cuenta nueva por hora salta antes o a la vez que el diario
		int created = 0;
		for (int i = 0; i < 12; i++) {
			MvcTestResult r = send(bob, "POST", "/api/v1/support/tickets",
					"{\"kind\":\"HELP\",\"title\":\"Duda %d\",\"body\":\"x\"}".formatted(i));
			if (r.getResponse().getStatus() == 201) {
				created++;
			}
		}
		assertThat(created).isEqualTo(10);
	}

	@Test
	void onlyTheTeamSeesItsNotificationPreference() {
		assertThat(send(ana, "GET", "/api/v1/me/notification-preferences", null)).bodyText()
			.contains("SUPPORT_REPLY")
			.doesNotContain("SUPPORT_NEW")
			.doesNotContain("SUPPORT_CLOSED");
		assertThat(send(admin, "GET", "/api/v1/me/notification-preferences", null)).bodyText().contains("SUPPORT_NEW");
		// Sin dispositivos, la prueba no envía nada ni falla
		assertThat(send(ana, "POST", "/api/v1/me/devices/test", null)).bodyJson()
			.extractingPath("$.devices")
			.isEqualTo(0);
	}

	private String create(LoggedIn who, String kind, String title) {
		MvcTestResult r = send(who, "POST", "/api/v1/support/tickets", """
				{"kind":"%s","title":"%s","body":"Lo explico aquí","context":{"page":"/h/gaming","app":true}}
				""".formatted(kind, title));
		assertThat(r).hasStatus(HttpStatus.CREATED);
		return JsonPath.read(AuthTestSupport.contentOf(r.getResponse()), "$.id");
	}

	private String idea(LoggedIn who, String id) {
		String body = AuthTestSupport
			.contentOf(send(who, "GET", "/api/v1/support/ideas?sort=NEWEST&size=100", null).getResponse());
		java.util.List<Object> found = JsonPath.read(body, "$.content[?(@.id == '" + id + "')]");
		return found.isEmpty() ? "" : com.jayway.jsonpath.Configuration.defaultConfiguration().jsonProvider().toJson(found);
	}

	private String thread(LoggedIn who, String id) {
		String body = AuthTestSupport.contentOf(send(who, "GET", "/api/v1/me/inbox?source=SUPPORT", null).getResponse());
		java.util.List<Object> found = JsonPath.read(body, "$[?(@.id == '" + id + "')]");
		return found.isEmpty() ? "" : com.jayway.jsonpath.Configuration.defaultConfiguration().jsonProvider().toJson(found);
	}

	private String status(String id) {
		return jdbc.sql("SELECT status FROM support_tickets WHERE id = CAST(:id AS uuid)")
			.param("id", id)
			.query(String.class)
			.single();
	}

	/** Los avisos llegan después del commit, en otro hilo. */
	private void awaitNotification(LoggedIn who, String type) {
		Instant end = Instant.now().plus(Duration.ofSeconds(10));
		while (Instant.now().isBefore(end)) {
			String body = AuthTestSupport.contentOf(send(who, "GET", "/api/v1/me/notifications?size=50", null).getResponse());
			if (body.contains("\"" + type + "\"")) {
				return;
			}
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
		}
		throw new AssertionError("No " + type + " notification for " + who.username());
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = mvc.method(HttpMethod.valueOf(method)).uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
