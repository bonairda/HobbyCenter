package com.hobbycenter.moderation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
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

/**
 * Acciones de moderación desde un reporte: avisar al autor, ocultar listas e items y
 * suspender cuentas (no la de un administrador).
 */
@IntegrationTest
class ModerationActionsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void warnHideAndSuspendFromReports() throws InterruptedException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn carol = auth.registerVerifyAndLogin();

		// Lista pública reportada: se oculta (pasa a privada) y su dueña recibe el aviso
		String list = JsonPath.read(body(send(ana, "POST", "/api/v1/me/lists", "{\"name\":\"Ofertas falsas\"}")), "$.id");
		String listReport = report(bob, "LIST", list);
		String sameList = report(carol, "LIST", list);
		assertThat(send(admin, "GET", "/api/v1/admin/reports?status=OPEN&size=100", null)).bodyJson()
			.extractingPath("$.content[?(@.id == '" + listReport + "')].targetAuthor")
			.asArray()
			.containsExactly(ana.username());
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + listReport + "/dismiss", "{\"warnAuthor\":true}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + listReport + "/resolve",
				"{\"resolution\":\"Enlaces engañosos\",\"removeContent\":true,\"warnAuthor\":true}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(bob, "GET", "/api/v1/lists/" + list, null)).hasStatus(HttpStatus.NOT_FOUND);
		// Los demás reportes de lo mismo se cierran con él, y quien lo puso también se entera
		assertThat(jdbc.sql("SELECT status FROM reports WHERE id = :id").param("id", UUID.fromString(sameList))
			.query(String.class)
			.single()).isEqualTo("RESOLVED");
		await(carol, "/api/v1/me/notifications",
				b -> JsonPath.<List<String>>read(b, "$.content[*].type").contains("REPORT_CLOSED"));
		String warning = await(ana, "/api/v1/me/notifications",
				b -> JsonPath.<List<String>>read(b, "$.content[*].type").contains("MODERATION_WARNING"));
		assertThat(JsonPath.<List<String>>read(warning, "$.content[?(@.type == 'MODERATION_WARNING')].payload.reason"))
			.containsExactly("Enlaces engañosos");
		// Los avisos de moderación no se pueden desactivar
		assertThat(send(ana, "GET", "/api/v1/me/notification-preferences", null)).bodyJson()
			.extractingPath("$[*].type")
			.asArray()
			.doesNotContain("MODERATION_WARNING", "ACCOUNT_SUSPENDED");

		// Item propuesto por ana y reportado: se retira del catálogo y ella recibe el rechazo
		UUID item = UUID.randomUUID();
		String anaId = JsonPath.read(body(send(ana, "GET", "/api/v1/me", null)), "$.id");
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, created_by)
				VALUES (:id, '01900000-0000-7000-8000-000000000701', '01900000-0000-7000-8000-000000000702', 1,
				        'Juego inventado', :slug, 'USER', 'PUBLISHED', CAST(:ana AS uuid))
				""").param("id", item).param("slug", "mod-" + item).param("ana", anaId).update();
		String itemReport = report(bob, "ITEM", item.toString());
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + itemReport + "/resolve",
				"{\"resolution\":\"No existe\",\"removeContent\":true}")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(jdbc.sql("SELECT status FROM items WHERE id = :id").param("id", item).query(String.class).single())
			.isEqualTo("REJECTED");
		await(ana, "/api/v1/me/notifications",
				b -> JsonPath.<List<String>>read(b, "$.content[*].type").contains("PROPOSAL_REJECTED"));

		// Perfil reportado: se suspende la cuenta (sesiones cerradas, sin poder entrar)
		String carolId = JsonPath.read(body(send(carol, "GET", "/api/v1/me", null)), "$.id");
		String userReport = report(bob, "USER", carolId);
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + userReport + "/resolve",
				"{\"resolution\":\"Acoso\",\"suspendAuthor\":true}")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(jdbc.sql("SELECT status FROM users WHERE id = CAST(:id AS uuid)").param("id", carolId)
			.query(String.class)
			.single()).isEqualTo("SUSPENDED");
		assertThat(auth.login(carol.email(), AuthTestSupport.PASSWORD)).hasStatus(HttpStatus.FORBIDDEN);
		awaitTrue(() -> jdbc.sql("SELECT count(*) FROM notifications WHERE recipient_id = CAST(:id AS uuid) AND type = 'ACCOUNT_SUSPENDED'")
			.param("id", carolId)
			.query(Long.class)
			.single() == 1);
		assertThat(jdbc.sql("SELECT count(*) FROM moderation_actions WHERE report_id = :r AND action IN ('SUSPEND', 'WARN')")
			.param("r", UUID.fromString(userReport))
			.query(Long.class)
			.single()).isEqualTo(2);

		// A un administrador no se le suspende desde un reporte
		String adminId = JsonPath.read(body(send(admin, "GET", "/api/v1/me", null)), "$.id");
		String adminReport = report(bob, "USER", adminId);
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + adminReport + "/resolve", "{\"suspendAuthor\":true}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
	}

	private String report(LoggedIn who, String type, String id) {
		MvcTestResult r = send(who, "POST", "/api/v1/reports",
				"{\"targetType\":\"%s\",\"targetId\":\"%s\",\"reason\":\"ABUSE\"}".formatted(type, id));
		assertThat(r).hasStatus(HttpStatus.CREATED);
		return JsonPath.read(body(r), "$.id");
	}

	private String await(LoggedIn who, String uri, Predicate<String> condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (true) {
			String b = body(send(who, "GET", uri, null));
			if (condition.test(b)) {
				return b;
			}
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met for " + uri + ": " + b);
			}
			Thread.sleep(150);
		}
	}

	private static void awaitTrue(java.util.function.BooleanSupplier condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (!condition.getAsBoolean()) {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met in time");
			}
			Thread.sleep(150);
		}
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString();
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
			default -> mvc.get().uri(uri);
		};
		if (who != null) {
			request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		}
		request.header(HttpHeaders.ACCEPT_LANGUAGE, "es");
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
