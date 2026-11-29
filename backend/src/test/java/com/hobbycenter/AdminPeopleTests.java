package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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

/** Ficha de persona, roles personalizados y «ver como esta persona» (ADR-089). */
@IntegrationTest
class AdminPeopleTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void personSheetSessionsAndNotes() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		auth.login(ana.email(), AuthTestSupport.PASSWORD); // otra sesión
		UUID id = userId(ana);

		assertThat(send(admin, HttpMethod.GET, "/api/v1/admin/users/" + id + "/facts", null)).bodyJson()
			.extractingPath("$[*].key")
			.asArray()
			.contains("collection", "posts", "reviews", "listings", "reportsMade");

		// Sesiones: dos; se cierra una y luego todas
		String sessions = body(send(admin, HttpMethod.GET, "/api/v1/admin/users/" + id + "/sessions", null));
		assertThat(JsonPath.<java.util.List<Object>>read(sessions, "$")).hasSize(2);
		String first = JsonPath.read(sessions, "$[0].id");
		assertThat(send(admin, HttpMethod.DELETE, "/api/v1/admin/users/" + id + "/sessions/" + first, null)).bodyJson()
			.extractingPath("$.revoked")
			.asNumber()
			.satisfies(n -> assertThat(n.intValue()).isPositive());
		assertThat(send(admin, HttpMethod.GET, "/api/v1/admin/users/" + id + "/sessions", null)).bodyJson()
			.extractingPath("$")
			.asArray()
			.hasSize(1);
		send(admin, HttpMethod.DELETE, "/api/v1/admin/users/" + id + "/sessions", null);
		assertThat(mvc.post().uri("/api/v1/auth/refresh").cookie(ana.refreshCookie()).exchange())
			.hasStatus(HttpStatus.UNAUTHORIZED);

		// Notas internas
		MvcTestResult note = send(admin, HttpMethod.POST, "/api/v1/admin/users/" + id + "/notes",
				"{\"body\":\"Pidió ayuda con su colección\"}");
		assertThat(note).hasStatus(HttpStatus.CREATED);
		String noteId = JsonPath.read(body(note), "$.id");
		assertThat(send(admin, HttpMethod.GET, "/api/v1/admin/users/" + id + "/notes", null)).bodyJson()
			.extractingPath("$[0].body")
			.isEqualTo("Pidió ayuda con su colección");
		assertThat(send(ana, HttpMethod.GET, "/api/v1/admin/users/" + id + "/notes", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, HttpMethod.DELETE, "/api/v1/admin/users/" + id + "/notes/" + noteId, null))
			.hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void customRolesCannotEscalatePrivileges() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn superAdmin = auth.admin(jdbc);
		String code = "SOPORTE_" + Long.toString(System.nanoTime(), 36).toUpperCase();

		// Crear, editar y ver un rol personalizado
		assertThat(send(superAdmin, HttpMethod.POST, "/api/v1/admin/roles",
				"{\"code\":\"%s\",\"name\":{\"es\":\"Soporte\",\"en\":\"Support\"},\"permissions\":[\"admin.access\",\"admin.user.read\"]}"
					.formatted(code))).hasStatus(HttpStatus.CREATED)
			.bodyJson()
			.extractingPath("$.system")
			.isEqualTo(false);
		assertThat(send(superAdmin, HttpMethod.PUT, "/api/v1/admin/roles/" + code,
				"{\"name\":{\"es\":\"Soporte\"},\"permissions\":[\"admin.access\",\"admin.user.read\",\"admin.impersonate\"]}"))
			.bodyJson()
			.extractingPath("$.permissions")
			.asArray()
			.contains("admin.impersonate");
		assertThat(send(superAdmin, HttpMethod.PUT, "/api/v1/admin/roles/ADMIN",
				"{\"name\":{\"es\":\"x\"},\"permissions\":[\"admin.access\"]}")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(superAdmin, HttpMethod.POST, "/api/v1/admin/roles",
				"{\"code\":\"MAL\",\"name\":{\"es\":\"Mal\"},\"permissions\":[\"no.existe\"]}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(superAdmin, HttpMethod.GET, "/api/v1/admin/roles/details", null)).bodyJson()
			.extractingPath("$[?(@.code == 'SUPER_ADMIN')].system")
			.asArray()
			.containsExactly(true);

		// Un ADMIN (sin admin.role.manage) no puede dar un rol con permisos que no tiene
		LoggedIn adminUser = auth.registerVerifyAndLogin();
		send(superAdmin, HttpMethod.PATCH, "/api/v1/admin/users/" + userId(adminUser),
				"{\"status\":\"ACTIVE\",\"roles\":[\"ADMIN\"]}");
		LoggedIn admin = AuthTestSupport.toLoggedIn(adminUser.username(), adminUser.email(),
				auth.login(adminUser.email(), AuthTestSupport.PASSWORD));
		LoggedIn target = auth.registerVerifyAndLogin();
		assertThat(send(admin, HttpMethod.PATCH, "/api/v1/admin/users/" + userId(target),
				"{\"status\":\"ACTIVE\",\"roles\":[\"%s\"]}".formatted(code))).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, HttpMethod.POST, "/api/v1/admin/roles",
				"{\"code\":\"OTRO_ROL\",\"name\":{\"es\":\"Otro\"},\"permissions\":[\"admin.access\"]}")).hasStatus(HttpStatus.FORBIDDEN);
		// Sin admin.impersonate en el rol, sí puede
		send(superAdmin, HttpMethod.PUT, "/api/v1/admin/roles/" + code,
				"{\"name\":{\"es\":\"Soporte\"},\"permissions\":[\"admin.access\",\"admin.user.read\"]}");
		assertThat(send(admin, HttpMethod.PATCH, "/api/v1/admin/users/" + userId(target),
				"{\"status\":\"ACTIVE\",\"roles\":[\"%s\"]}".formatted(code))).hasStatusOk();

		// Borrarlo se lo quita a quien lo tenía
		assertThat(send(superAdmin, HttpMethod.DELETE, "/api/v1/admin/roles/" + code, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(superAdmin, HttpMethod.GET, "/api/v1/admin/users/" + userId(target), null)).bodyJson()
			.extractingPath("$.roles")
			.asArray()
			.containsExactly("USER");
	}

	@Test
	void viewAsPersonIsReadOnlyAuditedAndNotified() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn superAdmin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID anaId = userId(ana);

		assertThat(send(superAdmin, HttpMethod.POST, "/api/v1/admin/users/" + anaId + "/impersonation",
				"{\"reason\":\"no\"}")).hasStatus(HttpStatus.BAD_REQUEST);
		MvcTestResult started = send(superAdmin, HttpMethod.POST, "/api/v1/admin/users/" + anaId + "/impersonation",
				"{\"reason\":\"No le carga su colección\"}");
		assertThat(started).hasStatusOk();
		String token = JsonPath.read(body(started), "$.accessToken");
		assertThat(JsonPath.<Integer>read(body(started), "$.expiresInSeconds")).isEqualTo(1800);

		// Ve lo que ve ella…
		assertThat(mvc.get().uri("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange())
			.bodyJson()
			.extractingPath("$.username")
			.isEqualTo(ana.username());
		// …pero no puede cambiar nada
		assertThat(mvc.put()
			.uri("/api/v1/me/following/" + bob.username())
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.exchange()).hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.extractingPath("$.type")
			.asString()
			.endsWith("impersonation-read-only");
		assertThat(mvc.post()
			.uri("/api/v1/impersonation/end")
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.exchange()).hasStatus(HttpStatus.NO_CONTENT);

		// Auditoría y aviso a la persona
		await(() -> jdbc.sql("""
				SELECT count(*) FROM audit_logs WHERE target_id = :u
				  AND action IN ('admin.user.impersonated', 'admin.user.impersonation_ended')
				""").param("u", anaId).query(Long.class).single() == 2);
		await(() -> jdbc.sql("SELECT count(*) FROM notifications WHERE recipient_id = :u AND type = 'ACCOUNT_VIEWED_BY_SUPPORT'")
			.param("u", anaId)
			.query(Long.class)
			.single() == 1);

		// Nunca sobre cuentas del equipo ni sin permiso
		assertThat(send(superAdmin, HttpMethod.POST, "/api/v1/admin/users/" + userId(superAdmin) + "/impersonation",
				"{\"reason\":\"Probar algo\"}")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		LoggedIn mod = auth.registerVerifyAndLogin();
		send(superAdmin, HttpMethod.PATCH, "/api/v1/admin/users/" + userId(mod), "{\"status\":\"ACTIVE\",\"roles\":[\"MODERATOR\"]}");
		assertThat(send(superAdmin, HttpMethod.POST, "/api/v1/admin/users/" + userId(mod) + "/impersonation",
				"{\"reason\":\"Probar algo\"}")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(bob, HttpMethod.POST, "/api/v1/admin/users/" + anaId + "/impersonation",
				"{\"reason\":\"Probar algo\"}")).hasStatus(HttpStatus.FORBIDDEN);
	}

	private UUID userId(LoggedIn who) {
		return jdbc.sql("SELECT id FROM users WHERE email = :e").param("e", who.email()).query(UUID.class).single();
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (!condition.getAsBoolean()) {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met in time");
			}
			Thread.sleep(100);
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
