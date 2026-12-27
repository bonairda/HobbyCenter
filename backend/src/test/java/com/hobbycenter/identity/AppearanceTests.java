package com.hobbycenter.identity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;

/** Apariencia personal ampliada (ADR-098): valores por defecto, guardado, validación y colores por hobby. */
@IntegrationTest
class AppearanceTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Test
	void defaultsSaveAndValidation() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(send(ana, "GET", "/api/v1/me", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.settings.appearance.theme").isEqualTo("VIVID");
			assertThat(json).extractingPath("$.settings.appearance.buttons").isEqualTo("ICON_TEXT");
			assertThat(json).extractingPath("$.settings.appearance.motion").isEqualTo("SYSTEM");
			assertThat(json).extractingPath("$.settings.appearance.cardFields").asArray()
				.containsExactly("RATING", "PRICE", "OWNED", "TYPE", "DATE");
		});

		assertThat(send(ana, "PUT", "/api/v1/me/preferences", """
				{"appearance":{"accent":"ROSE","corners":"EXTRA","density":"COMPACT","theme":"RETRO","buttons":"ICON",
				 "fontSize":"LARGE","font":"READABLE","background":"PATTERN","listView":"COMPACT","cardFields":["PRICE","RATING"],
				 "contrast":"HIGH","colorVision":"DEUTAN","motion":"REDUCED","hobbyColors":{"gaming":"#FF8800"}}}
				""")).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.appearance.theme").isEqualTo("RETRO");
			assertThat(json).extractingPath("$.appearance.buttons").isEqualTo("ICON");
			assertThat(json).extractingPath("$.appearance.fontSize").isEqualTo("LARGE");
			// Los campos de las tarjetas van siempre en el mismo orden; los colores, en minúsculas
			assertThat(json).extractingPath("$.appearance.cardFields").asArray().containsExactly("RATING", "PRICE");
			assertThat(json).extractingPath("$.appearance.hobbyColors.gaming").isEqualTo("#ff8800");
		});

		// Una apariencia antigua (solo tres campos) sigue valiendo: lo demás, por defecto
		assertThat(send(ana, "PUT", "/api/v1/me/preferences",
				"{\"appearance\":{\"accent\":\"GREEN\",\"corners\":\"SOFT\",\"density\":\"COMFORTABLE\"}}")).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.appearance.theme").isEqualTo("VIVID");
				assertThat(json).extractingPath("$.appearance.hobbyColors").isEqualTo(java.util.Map.of());
			});

		for (String bad : new String[] { "\"theme\":\"NEON\"", "\"cardFields\":[\"COLOR\"]",
				"\"hobbyColors\":{\"gaming\":\"red\"}", "\"hobbyColors\":{\"Mal Slug\":\"#000000\"}" }) {
			assertThat(send(ana, "PUT", "/api/v1/me/preferences",
					"{\"appearance\":{\"accent\":\"GREEN\",\"corners\":\"SOFT\",\"density\":\"COMFORTABLE\"," + bad + "}}"))
				.hasStatus(HttpStatus.BAD_REQUEST);
		}
	}

	/** Pantalla al abrir y accesos rápidos (ADR-347): se guardan aparte y no tocan lo demás. */
	@Test
	void startScreenAndShortcuts() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(send(ana, "GET", "/api/v1/me", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.settings.start.open").isEqualTo("HOME");
			assertThat(json).extractingPath("$.settings.start.shortcuts").asArray().isEmpty();
		});

		assertThat(send(ana, "PUT", "/api/v1/me/preferences", """
				{"start":{"open":"HOBBY","hobby":"tcg","section":"POKEMON","shortcuts":[
				 {"route":"/h/tcg/scan","section":"POKEMON"},{"route":"/lists/abc","label":"Mis cartas","icon":"list"}]}}
				""")).hasStatusOk();
		send(ana, "PUT", "/api/v1/me/preferences", "{\"home\":{\"mode\":\"ROTATE\",\"intervalSeconds\":60}}");
		assertThat(send(ana, "GET", "/api/v1/me", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.settings.start.open").isEqualTo("HOBBY");
			assertThat(json).extractingPath("$.settings.start.section").isEqualTo("POKEMON");
			assertThat(json).extractingPath("$.settings.start.shortcuts[*].route").asArray()
				.containsExactly("/h/tcg/scan", "/lists/abc");
			assertThat(json).extractingPath("$.settings.start.shortcuts[1].label").isEqualTo("Mis cartas");
			assertThat(json).extractingPath("$.settings.home.mode").isEqualTo("ROTATE");
		});

		String nine = java.util.Collections.nCopies(9, "{\"route\":\"/lists\"}").toString();
		for (String bad : new String[] { "\"open\":\"OTHER\",\"shortcuts\":[]", "\"open\":\"HOBBY\",\"shortcuts\":[]",
				"\"open\":\"HOME\"", "\"open\":\"HOME\",\"shortcuts\":" + nine,
				"\"open\":\"HOME\",\"shortcuts\":[{\"route\":\"//evil.example\"}]",
				"\"open\":\"HOME\",\"shortcuts\":[{\"route\":\"javascript:alert(1)\"}]" }) {
			assertThat(send(ana, "PUT", "/api/v1/me/preferences", "{\"start\":{" + bad + "}}"))
				.hasStatus(HttpStatus.BAD_REQUEST);
		}
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = "PUT".equals(method) ? mvc.put().uri(uri) : mvc.get().uri(uri);
		request = request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
