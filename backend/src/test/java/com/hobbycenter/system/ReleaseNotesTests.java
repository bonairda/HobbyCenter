package com.hobbycenter.system;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/** Novedades por versión: la última por defecto, elegir otra, idioma y edición (ADR-060). */
@IntegrationTest
class ReleaseNotesTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void releasesAreListedNewestFirstAndEditable() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();

		// Historial sembrado: ordenado por versión (0.15.1 entre 0.16.0 y 0.15.0, 0.10.0 después de 0.9.0)
		List<String> versions = JsonPath.read(mvc.get().uri("/api/v1/releases").exchange().getResponse().getContentAsString(),
				"$[*].version");
		// Las migraciones no pasan por la validación: un tipo desconocido no se vería en pantalla
		assertThat(jdbc.sql("select distinct c ->> 'type' from releases, jsonb_array_elements(changes) c")
			.query(String.class)
			.list()).isSubsetOf("NEW", "IMPROVED", "FIXED", "SECURITY");
		// La última cambia en cada fase; las anteriores mantienen su orden
		String latest = versions.getFirst();
		assertThat(versions).containsSubsequence("0.17.0", "0.16.0", "0.15.1", "0.15.0");
		assertThat(versions.indexOf("0.10.0")).isLessThan(versions.indexOf("0.9.0"));
		assertThat(mvc.get().uri("/api/v1/releases/latest").header(HttpHeaders.ACCEPT_LANGUAGE, "es")).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.version").isEqualTo(latest);
			assertThat(json).extractingPath("$.latest").isEqualTo(true);
		});
		assertThat(mvc.get().uri("/api/v1/releases/0.15.1").header(HttpHeaders.ACCEPT_LANGUAGE, "en")).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.title").isEqualTo("Fixes and improvements");
				assertThat(json).extractingPath("$.latest").isEqualTo(false);
				assertThat(json).extractingPath("$.changes[?(@.type == 'FIXED')].text")
					.asArray()
					.containsExactly("The tracking board only showed 100 items.");
			});
		assertThat(mvc.get().uri("/api/v1/releases/0.17.0").header(HttpHeaders.ACCEPT_LANGUAGE, "es")).bodyJson()
			.extractingPath("$.title")
			.isEqualTo("Escanear para añadir");
		assertThat(mvc.get().uri("/api/v1/releases/9.9.8")).hasStatus(HttpStatus.NOT_FOUND);

		// Edición: borrador oculto, al publicarlo pasa a ser la última
		String body = """
				{"releasedOn": "2026-12-01", "title": {"es": "Versión de prueba", "en": "Test release"},
				 "changes": [{"type": "FIXED", "text": {"es": "Arreglado", "en": "Fixed"}}], "published": false}
				""";
		assertThat(put(ana, "9.9.9", body)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(put(admin, "9.9.9", body)).hasStatusOk();
		assertThat(mvc.get().uri("/api/v1/releases/9.9.9")).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri("/api/v1/admin/releases").header(HttpHeaders.AUTHORIZATION, admin.bearer())).bodyJson()
			.extractingPath("$[0].version")
			.isEqualTo("9.9.9");
		assertThat(put(admin, "9.9.9", body.replace("\"published\": false", "\"published\": true"))).hasStatusOk();
		assertThat(mvc.get().uri("/api/v1/releases/latest")).bodyJson().extractingPath("$.version").isEqualTo("9.9.9");

		// Validación
		assertThat(put(admin, "v1", body)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(put(admin, "9.9.7", body.replace("FIXED", "OTHER"))).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(put(admin, "9.9.7", body.replace("\"es\": \"Arreglado\", ", ""))).hasStatus(HttpStatus.BAD_REQUEST);

		assertThat(mvc.delete().uri("/api/v1/admin/releases/9.9.9").header(HttpHeaders.AUTHORIZATION, admin.bearer()))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mvc.get().uri("/api/v1/releases/latest")).bodyJson().extractingPath("$.version").isEqualTo(latest);
	}

	private org.springframework.test.web.servlet.assertj.MvcTestResult put(LoggedIn who, String version, String body) {
		return mvc.put()
			.uri("/api/v1/admin/releases/" + version)
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

}
