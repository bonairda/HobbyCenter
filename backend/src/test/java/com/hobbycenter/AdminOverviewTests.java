package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;

/** Resumen del panel de administración y consulta de la auditoría (ADR-072). */
@IntegrationTest
class AdminOverviewTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void overviewShowsOnlyWhatTheViewerCanHandle() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn user = auth.registerVerifyAndLogin();

		assertThat(get(user, "/api/v1/admin/overview")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(admin, "/api/v1/admin/overview")).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[*].key")
				.asArray()
				.contains("pendingItems", "openReports", "openDisputes", "activeUsers", "newUsersWeek", "premiumUsers",
						"failedLogins24h", "activeListings");
			// Primero lo que hay que atender
			assertThat(json).extractingPath("$[0].group").isEqualTo("ATTENTION");
		});
		long active = jdbc.sql("SELECT count(*) FROM users WHERE status = 'ACTIVE' AND deleted_at IS NULL")
			.query(Long.class)
			.single();
		assertThat(get(admin, "/api/v1/admin/overview")).bodyJson()
			.extractingPath("$[?(@.key == 'activeUsers')].value")
			.asArray()
			.containsExactly((int) active);
	}

	@Test
	void workCentreQueuesSystemHealthAndTrends() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn user = auth.registerVerifyAndLogin();
		// Una propuesta pendiente: su cola dice desde cuándo espera
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, created_at)
				SELECT gen_random_uuid(), t.hobby_id, t.id, 1, 'Pendiente antigua', 'pa-' || gen_random_uuid(), 'USER', 'PENDING_REVIEW',
				       now() - interval '3 days'
				FROM content_types t WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").update();
		assertThat(get(admin, "/api/v1/admin/overview")).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[?(@.key == 'pendingItems')].oldest").asArray().singleElement().isNotNull();
			// La revisión preventiva va aparte de los reportes de personas
			assertThat(json).extractingPath("$[?(@.key == 'preventiveReviews')].route").asArray()
				.containsExactly("/admin/reports?origin=automatic");
			// Estado del sistema
			assertThat(json).extractingPath("$[?(@.group == 'SYSTEM')].key").asArray()
				.contains("failedDeliveries24h", "stuckDeliveries", "failedImports7d");
		});

		// Tendencias: una serie por día; las de pago solo con permiso de facturación
		assertThat(get(admin, "/api/v1/admin/overview/trends?days=30")).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.series[*].key").asArray()
				.contains("signups", "itemsPublished", "forumPosts", "activities", "listings", "paidSubscriptions");
			assertThat(json).extractingPath("$.series[0].counts").asArray().hasSize(30);
		});
		java.util.List<Integer> signups = com.jayway.jsonpath.JsonPath.read(
				get(admin, "/api/v1/admin/overview/trends?days=7").getResponse().getContentAsString(),
				"$.series[?(@.key == 'signups')].counts[-1]");
		assertThat(signups).singleElement().satisfies(n -> assertThat(n).isGreaterThanOrEqualTo(1));
		assertThat(get(user, "/api/v1/admin/overview/trends")).hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void auditLogCanBeSearched() throws InterruptedException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn user = auth.registerVerifyAndLogin();
		auth.login(user.username(), "wrong-password-123");

		// Los listeners de auditoría son asíncronos (tras commit)
		waitFor("SELECT count(*) FROM audit_logs a JOIN users u ON u.id = a.actor_id WHERE a.action = 'auth.login' AND u.username = '"
				+ user.username() + "'");

		assertThat(get(user, "/api/v1/admin/audit")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(admin, "/api/v1/admin/audit?actor=@" + user.username() + "&size=10")).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.content[*].actorUsername").asArray().containsOnly(user.username());
				assertThat(json).extractingPath("$.content[*].action").asArray().contains("auth.login");
			});
		assertThat(get(admin, "/api/v1/admin/audit?action=auth.&actor=@" + user.username())).bodyJson()
			.extractingPath("$.content[*].action")
			.asArray()
			.allSatisfy(a -> assertThat((String) a).startsWith("auth."));
		assertThat(get(admin, "/api/v1/admin/audit?actor=@nadie-" + System.nanoTime())).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);
		assertThat(get(admin, "/api/v1/admin/audit/stats?actor=@" + user.username())).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.days[*].family").asArray().contains("auth");
			assertThat(json).extractingPath("$.actors[0].username").isEqualTo(user.username());
			assertThat(json).extractingPath("$.actions[*].key").asArray().contains("auth.login");
		});
		assertThat(get(user, "/api/v1/admin/audit/stats")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(get(admin, "/api/v1/admin/audit/actions")).bodyJson().extractingPath("$").asArray().contains("auth.login");
	}

	private void waitFor(String countSql) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (Instant.now().isBefore(deadline)) {
			if (jdbc.sql(countSql).query(Long.class).single() > 0) {
				return;
			}
			Thread.sleep(100);
		}
		throw new AssertionError("Sin entradas de auditoría");
	}

	private MvcTestResult get(LoggedIn who, String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer()).exchange();
	}

}
