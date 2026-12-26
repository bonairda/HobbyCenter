package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/** Ajustes tipados con historial, anuncios y comunicaciones a grupos (ADR-090, ADR-091). */
@IntegrationTest
class AdminCommsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ApplicationContext context;

	@Test
	void typedSettingsWithHistoryAndRevert() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		String key = "moderation.new_account_days";

		assertThat(send(admin, HttpMethod.GET, "/api/v1/admin/system-settings", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[?(@.key == '" + key + "')].definition.type").asArray().containsExactly("INTEGER");
			assertThat(json).extractingPath("$[?(@.key == 'moderation.blocked_domains')].definition.group").asArray()
				.containsExactly("moderation");
		});
		// Validación por tipo
		assertThat(send(admin, HttpMethod.PUT, "/api/v1/admin/system-settings/" + key, "{\"value\":500}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, HttpMethod.PUT, "/api/v1/admin/system-settings/" + key, "{\"value\":\"siete\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, HttpMethod.PUT, "/api/v1/admin/system-settings/no.existe", "{\"value\":1}"))
			.hasStatus(HttpStatus.NOT_FOUND);
		// Las listas de dominios se normalizan
		assertThat(send(admin, HttpMethod.PUT, "/api/v1/admin/system-settings/moderation.blocked_domains",
				"{\"value\":[\"https://www.Spam.example/x\",\"spam.example\"]}")).bodyJson()
			.extractingPath("$.value")
			.asArray()
			.containsExactly("spam.example");
		assertThat(send(admin, HttpMethod.PUT, "/api/v1/admin/system-settings/moderation.blocked_domains",
				"{\"value\":[\"no es un dominio\"]}")).hasStatus(HttpStatus.BAD_REQUEST);

		// Historial y volver atrás
		send(admin, HttpMethod.PUT, "/api/v1/admin/system-settings/" + key, "{\"value\":14}");
		String history = body(send(admin, HttpMethod.GET, "/api/v1/admin/system-settings/" + key + "/history", null));
		assertThat(JsonPath.<Integer>read(history, "$[0].newValue")).isEqualTo(14);
		assertThat(JsonPath.<String>read(history, "$[0].changedBy")).isNotBlank();
		String changeId = JsonPath.read(history, "$[0].id");
		assertThat(send(admin, HttpMethod.POST, "/api/v1/admin/system-settings/" + key + "/revert",
				"{\"changeId\":\"%s\"}".formatted(changeId))).bodyJson()
			.extractingPath("$.value")
			.isEqualTo(7);
		send(admin, HttpMethod.PUT, "/api/v1/admin/system-settings/moderation.blocked_domains", "{\"value\":[]}");
	}

	@Test
	void announcementsFollowDatesAndAudience() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		String tag = "Anuncio " + UUID.randomUUID();

		assertThat(send(admin, HttpMethod.POST, "/api/v1/admin/announcements",
				"{\"message\":{\"es\":\"%s todos\"},\"level\":\"WARNING\",\"audience\":\"ALL\"}".formatted(tag)))
			.hasStatus(HttpStatus.CREATED);
		send(admin, HttpMethod.POST, "/api/v1/admin/announcements",
				"{\"message\":{\"es\":\"%s sesión\"},\"audience\":\"AUTHENTICATED\"}".formatted(tag));
		send(admin, HttpMethod.POST, "/api/v1/admin/announcements",
				"{\"message\":{\"es\":\"%s tiendas\"},\"audience\":\"SHOP_TEAM\"}".formatted(tag));
		send(admin, HttpMethod.POST, "/api/v1/admin/announcements",
				"{\"message\":{\"es\":\"%s futuro\"},\"startsAt\":\"2099-01-01T00:00:00Z\"}".formatted(tag));

		assertThat(mvc.get().uri("/api/v1/announcements/active").exchange()).bodyJson()
			.extractingPath("$[*].message")
			.asArray()
			.contains(tag + " todos")
			.doesNotContain(tag + " sesión", tag + " tiendas", tag + " futuro");
		assertThat(send(ana, HttpMethod.GET, "/api/v1/announcements/active", null)).bodyJson()
			.extractingPath("$[*].message")
			.asArray()
			.contains(tag + " todos", tag + " sesión")
			.doesNotContain(tag + " tiendas");
		// Secundario y fijo (ADR-323)
		send(admin, HttpMethod.POST, "/api/v1/admin/announcements",
				"{\"message\":{\"es\":\"%s fijo\"},\"placement\":\"SECONDARY\",\"dismissible\":false}".formatted(tag));
		assertThat(send(ana, HttpMethod.GET, "/api/v1/announcements/active", null)).bodyJson()
			.extractingPath("$[?(@.message == '" + tag + " fijo')].placement")
			.asArray()
			.containsExactly("SECONDARY");
		assertThat(send(ana, HttpMethod.GET, "/api/v1/announcements/active", null)).bodyJson()
			.extractingPath("$[?(@.dismissible == false)].message")
			.asArray()
			.containsExactly(tag + " fijo");
		assertThat(send(ana, HttpMethod.POST, "/api/v1/admin/announcements", "{\"message\":{\"es\":\"x\"}}"))
			.hasStatus(HttpStatus.FORBIDDEN);
		jdbc.sql("DELETE FROM announcements WHERE message_i18n ->> 'es' LIKE :t").param("t", tag + "%").update();
	}

	@Test
	void broadcastsReachTheirSegmentAndEmailOnlyWithConsent() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn carla = auth.registerVerifyAndLogin();
		// Segmento: idioma inglés (Ana y Bob); solo Bob acepta los anuncios por email
		jdbc.sql("UPDATE user_settings SET language = 'en' WHERE user_id IN (:ids)")
			.param("ids", List.of(userId(ana), userId(bob)))
			.update();
		assertThat(send(bob, HttpMethod.PUT, "/api/v1/me/notification-preferences",
				"[{\"type\":\"ANNOUNCEMENT\",\"inApp\":true,\"email\":true,\"push\":true}]")).hasStatusOk();

		String body = """
				{"title":{"es":"Novedad","en":"News"},"body":{"es":"Hola","en":"Hello"},"link":"/changelog",
				 "channels":["EMAIL"],"segments":[{"key":"LANGUAGE","param":"en"}]}
				""";
		MvcTestResult created = send(admin, HttpMethod.POST, "/api/v1/admin/broadcasts", body);
		assertThat(created).hasStatus(HttpStatus.CREATED);
		String id = JsonPath.read(body(created), "$.id");
		assertThat(JsonPath.<List<String>>read(body(created), "$.channels")).contains("IN_APP", "EMAIL");

		// Recuento: incluye a Ana y Bob (y otras cuentas en inglés de otras pruebas)
		long recipients = ((Number) JsonPath.read(body(send(admin, HttpMethod.POST, "/api/v1/admin/audience-segments/count",
				"[{\"key\":\"LANGUAGE\",\"param\":\"en\"}]")), "$.recipients")).longValue();
		assertThat(recipients).isGreaterThanOrEqualTo(2);

		// Prueba a una misma
		assertThat(send(admin, HttpMethod.POST, "/api/v1/admin/broadcasts/" + id + "/test", null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(count("SELECT count(*) FROM notifications WHERE recipient_id = :u AND type = 'ANNOUNCEMENT'", userId(admin)))
			.isGreaterThanOrEqualTo(1);

		// Programar ahora y enviar
		assertThat(send(admin, HttpMethod.POST, "/api/v1/admin/broadcasts/" + id + "/schedule", "{}")).bodyJson()
			.extractingPath("$.status")
			.isEqualTo("SCHEDULED");
		assertThat(send(admin, HttpMethod.PUT, "/api/v1/admin/broadcasts/" + id, body))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		invoke("broadcastService", "sendDue");
		assertThat(send(admin, HttpMethod.GET, "/api/v1/admin/broadcasts", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[?(@.id == '" + id + "')].status").asArray().containsExactly("SENT");
		});
		String q = "SELECT count(*) FROM notifications WHERE recipient_id = :u AND type = 'ANNOUNCEMENT' AND payload ->> 'broadcastId' = '" + id + "'";
		assertThat(count(q, userId(ana))).isEqualTo(1);
		assertThat(count(q, userId(bob))).isEqualTo(1);
		assertThat(count(q, userId(carla))).isZero();
		String emails = "SELECT count(*) FROM notification_deliveries d JOIN notifications n ON n.id = d.notification_id"
				+ " WHERE d.channel = 'EMAIL' AND n.recipient_id = :u AND n.payload ->> 'broadcastId' = '" + id + "'";
		assertThat(count(emails, userId(bob))).isEqualTo(1);
		assertThat(count(emails, userId(ana))).isZero();
		// Su bandeja lo muestra en su idioma
		assertThat(send(ana, HttpMethod.GET, "/api/v1/me/notifications", null)).bodyJson()
			.extractingPath("$.content[0].payload.title.en")
			.isEqualTo("News");

		assertThat(send(ana, HttpMethod.GET, "/api/v1/admin/broadcasts", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, HttpMethod.POST, "/api/v1/admin/broadcasts",
				body.replace("LANGUAGE", "NO_EXISTE"))).hasStatus(HttpStatus.BAD_REQUEST);
	}

	private long count(String sql, UUID user) {
		return jdbc.sql(sql).param("u", user).query(Long.class).single();
	}

	private UUID userId(LoggedIn who) {
		return jdbc.sql("SELECT id FROM users WHERE email = :e").param("e", who.email()).query(UUID.class).single();
	}

	private void invoke(String bean, String method) {
		Object target = context.getBean(bean);
		try {
			var m = target.getClass().getMethod(method);
			m.setAccessible(true);
			m.invoke(target);
		}
		catch (ReflectiveOperationException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private MvcTestResult send(LoggedIn who, HttpMethod method, String uri, String json) {
		var request = mvc.method(method).uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

}
