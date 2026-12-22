package com.hobbycenter.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/**
 * Puesta en marcha (ADR-110): las comprobaciones de cada módulo y la carga inicial del catálogo, que
 * activa y lanza las fuentes sin clave y deja para luego las que la piden. Las fuentes apuntan a una
 * dirección local cerrada: las importaciones fallan al momento sin salir a internet.
 */
@IntegrationTest
@TestPropertySource(properties = { "hobbycenter.integration.anilist.api-url=http://127.0.0.1:9",
		"hobbycenter.integration.scryfall.api-url=http://127.0.0.1:9",
		"hobbycenter.integration.openlibrary.api-url=http://127.0.0.1:9",
		"hobbycenter.integration.tcgdex.api-url=http://127.0.0.1:9",
		"hobbycenter.integration.optcg.api-url=http://127.0.0.1:9",
		"hobbycenter.integration.musicbrainz.api-url=http://127.0.0.1:9",
		"hobbycenter.integration.listenbrainz.api-url=http://127.0.0.1:9",
		"hobbycenter.integration.ygoprodeck.api-url=http://127.0.0.1:9" })
class SetupTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void checksAndInitialCatalogLoad() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		List<String> wasActive = jdbc.sql("SELECT code FROM integrations WHERE active").query(String.class).list();

		assertThat(send(ana, "GET", "/api/v1/admin/setup/checks", null)).hasStatus(403);
		String checks = body(send(admin, "GET", "/api/v1/admin/setup/checks", null));
		assertThat(JsonPath.<List<String>>read(checks, "$[*].key")).contains("admins", "adminMfa", "email", "catalog",
				"catalogKeys", "payments", "ai");
		// Aviso de revisar las fuentes antes de abrir (ADR-238): se da por hecho con un ajuste
		assertThat(JsonPath.<List<Boolean>>read(checks, "$[?(@.key == 'dataSources')].done")).containsExactly(false);
		assertThat(send(admin, "PUT", "/api/v1/admin/system-settings/integration.sources-reviewed", "{\"value\":true}"))
			.hasStatus2xxSuccessful();
		assertThat(JsonPath.<List<Boolean>>read(body(send(admin, "GET", "/api/v1/admin/setup/checks", null)),
				"$[?(@.key == 'dataSources')].done")).containsExactly(true);
		assertThat(JsonPath.<List<Boolean>>read(checks, "$[?(@.key == 'admins')].done")).containsExactly(true);
		// Los imprescindibles primero
		assertThat(JsonPath.<String>read(checks, "$[0].level")).isEqualTo("REQUIRED");

		String sources = body(send(admin, "GET", "/api/v1/admin/setup/catalog", null));
		assertThat(JsonPath.<List<String>>read(sources, "$[?(@.code == 'IGDB')].state")).containsExactly("NEEDS_CREDENTIALS");
		assertThat(JsonPath.<List<String>>read(sources, "$[?(@.code == 'ANILIST')].state")).containsExactly("READY");

		assertThat(send(admin, "POST", "/api/v1/admin/setup/catalog/load", "{\"perSource\":0}")).hasStatus(400);
		assertThat(send(ana, "POST", "/api/v1/admin/setup/catalog/load", null)).hasStatus(403);
		String result = body(send(admin, "POST", "/api/v1/admin/setup/catalog/load", "{\"perSource\":5}"));
		assertThat(JsonPath.<List<String>>read(result, "$[?(@.code == 'IGDB')].outcome")).containsExactly("NEEDS_CREDENTIALS");
		assertThat(JsonPath.<List<String>>read(result, "$[?(@.code == 'ANILIST')].outcome")).containsExactly("STARTED");
		// La fuente sin clave queda activada y con su importación
		assertThat(jdbc.sql("SELECT active FROM integrations WHERE code = 'ANILIST'").query(Boolean.class).single()).isTrue();
		assertThat(jdbc.sql("""
				SELECT count(*) FROM integration_jobs j JOIN integrations i ON i.id = j.integration_id
				WHERE i.code = 'ANILIST' AND j.type = 'FULL'
				""").query(Long.class).single()).isPositive();

		// Se deja como estaba para el resto de pruebas
		jdbc.sql("UPDATE integrations SET active = (code IN (:codes))")
			.param("codes", wasActive.isEmpty() ? List.of("-") : wasActive)
			.update();
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	/** El correo de prueba llega a la propia cuenta; solo para la administración. */
	@Test
	void testEmailGoesToTheAdminAccount() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		assertThat(send(ana, "POST", "/api/v1/admin/setup/test-email", null)).hasStatus(HttpStatus.FORBIDDEN);
		int before = mail.sent().size();
		assertThat(send(admin, "POST", "/api/v1/admin/setup/test-email", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.sent").isEqualTo(true);
			assertThat(json).extractingPath("$.to").isEqualTo("admin@test.hobbycenter");
		});
		assertThat(mail.sent().subList(before, mail.sent().size()))
			.anySatisfy(m -> assertThat(m.to()).isEqualTo("admin@test.hobbycenter"));
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request = request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
