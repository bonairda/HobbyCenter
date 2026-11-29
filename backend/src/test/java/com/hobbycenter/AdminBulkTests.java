package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;

/** Acciones en bloque del panel y orden de la tabla de personas (ADR-088). */
@IntegrationTest
class AdminBulkTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void itemsUsersAndReportsInBulk() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();

		// Items: dos propuestas se publican; una ya publicada no se puede «publicar» y no frena el resto
		UUID p1 = item("PENDING_REVIEW");
		UUID p2 = item("PENDING_REVIEW");
		UUID published = item("PUBLISHED");
		assertThat(send(admin, "/api/v1/admin/items/bulk",
				"{\"ids\":[\"%s\",\"%s\",\"%s\"],\"action\":\"PUBLISH\"}".formatted(p1, published, p2))).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$[*].ok").asArray().containsExactly(true, false, true);
				assertThat(json).extractingPath("$[1].error").isEqualTo("invalid-status");
			});
		assertThat(status(p1)).isEqualTo("PUBLISHED");
		// Retirar del catálogo
		assertThat(send(admin, "/api/v1/admin/items/bulk",
				"{\"ids\":[\"%s\",\"%s\"],\"action\":\"HIDE\",\"reason\":\"Duplicado\"}".formatted(p1, published))).bodyJson()
			.extractingPath("$[*].ok")
			.asArray()
			.containsOnly(true);
		assertThat(status(published)).isEqualTo("REJECTED");
		assertThat(send(ana, "/api/v1/admin/items/bulk", "{\"ids\":[\"%s\"],\"action\":\"PUBLISH\"}".formatted(p2)))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "/api/v1/admin/items/bulk", "{\"ids\":[],\"action\":\"PUBLISH\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);

		// Personas: suspender dos; a una misma no
		UUID anaId = userId(ana);
		UUID bobId = userId(bob);
		UUID adminId = userId(admin);
		assertThat(send(admin, "/api/v1/admin/users/bulk",
				"{\"ids\":[\"%s\",\"%s\",\"%s\"],\"action\":\"SUSPEND\"}".formatted(anaId, bobId, adminId))).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$[*].ok").asArray().containsExactly(true, true, false);
				assertThat(json).extractingPath("$[2].error").isEqualTo("cannot-modify-self");
			});
		assertThat(jdbc.sql("SELECT count(*) FROM users WHERE id IN (:ids) AND status = 'SUSPENDED'")
			.param("ids", java.util.List.of(anaId, bobId))
			.query(Long.class)
			.single()).isEqualTo(2);
		assertThat(send(admin, "/api/v1/admin/users/bulk",
				"{\"ids\":[\"%s\",\"%s\"],\"action\":\"REACTIVATE\"}".formatted(anaId, bobId))).bodyJson()
			.extractingPath("$[*].ok")
			.asArray()
			.containsOnly(true);
		// La auditoría registra cada cambio
		// La auditoría registra cada cambio (sus listeners van tras el commit)
		java.time.Instant deadline = java.time.Instant.now().plusSeconds(10);
		long audited = 0;
		while (audited < 4 && java.time.Instant.now().isBefore(deadline)) {
			audited = jdbc.sql("SELECT count(*) FROM audit_logs WHERE action = 'admin.user.status_changed' AND target_id IN (:ids)")
				.param("ids", java.util.List.of(anaId, bobId))
				.query(Long.class)
				.single();
			Thread.sleep(100);
		}
		assertThat(audited).isEqualTo(4);

		// Orden de la tabla de personas
		assertThat(get(admin, "/api/v1/admin/users?q=" + ana.username() + "&sort=username,asc")).hasStatusOk();
		assertThat(get(admin, "/api/v1/admin/users?sort=createdAt,asc&size=100")).bodyJson().satisfies(json -> {
			java.util.List<String> dates = com.jayway.jsonpath.JsonPath.read(json.getJson(), "$.content[*].createdAt");
			assertThat(dates.stream().map(java.time.Instant::parse).toList()).isSorted();
		});

		// Reportes: descartar dos de golpe
		UUID r1 = report(ana, p2);
		UUID r2 = report(bob, p2);
		assertThat(send(admin, "/api/v1/admin/reports/bulk",
				"{\"ids\":[\"%s\",\"%s\"],\"action\":\"DISMISS\",\"resolution\":\"Sin motivo\"}".formatted(r1, r2))).bodyJson()
			.extractingPath("$[*].ok")
			.asArray()
			.containsOnly(true);
		assertThat(jdbc.sql("SELECT count(*) FROM reports WHERE id IN (:ids) AND status = 'DISMISSED'")
			.param("ids", java.util.List.of(r1, r2))
			.query(Long.class)
			.single()).isEqualTo(2);
		// Cerrar otra vez: falla cada uno, sin error de la petición
		assertThat(send(admin, "/api/v1/admin/reports/bulk",
				"{\"ids\":[\"%s\"],\"action\":\"RESOLVE\"}".formatted(r1))).bodyJson()
			.extractingPath("$[0].ok")
			.isEqualTo(false);
	}

	private UUID item(String status) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'USER', :status FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", "Bloque " + id).param("slug", "bulk-" + id).param("status", status)
			.update();
		return id;
	}

	private String status(UUID item) {
		return jdbc.sql("SELECT status FROM items WHERE id = :id").param("id", item).query(String.class).single();
	}

	private UUID report(LoggedIn who, UUID item) {
		send(who, "/api/v1/reports", "{\"targetType\":\"ITEM\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(item));
		return jdbc.sql("""
				SELECT r.id FROM reports r JOIN users u ON u.id = r.reporter_id
				WHERE r.target_id = :t AND u.username = :u
				""").param("t", item).param("u", who.username()).query(UUID.class).single();
	}

	private UUID userId(LoggedIn who) {
		return jdbc.sql("SELECT id FROM users WHERE email = :e").param("e", who.email()).query(UUID.class).single();
	}

	private MvcTestResult send(LoggedIn who, String uri, String json) {
		return mvc.post()
			.uri(uri)
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content(json)
			.exchange();
	}

	private MvcTestResult get(LoggedIn who, String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer()).exchange();
	}

}
