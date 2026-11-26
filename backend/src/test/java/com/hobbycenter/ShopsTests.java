package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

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

/** Tiendas gestionadas por sus miembros y cambio a la tienda desde el menú (ADR-076). */
@IntegrationTest
class ShopsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void ownersRunTheirShopWithATeam() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn staff = auth.registerVerifyAndLogin();
		LoggedIn stranger = auth.registerVerifyAndLogin();

		MvcTestResult created = send(owner, HttpMethod.POST, "/api/v1/shops",
				"{\"name\":\"Cartas Málaga\",\"city\":\"Málaga\",\"website\":\"https://cartas.example\"}");
		assertThat(created).hasStatus(HttpStatus.CREATED);
		String body = AuthTestSupport.contentOf(created.getResponse());
		String id = JsonPath.read(body, "$.id");
		String slug = JsonPath.read(body, "$.slug");
		assertThat(slug).startsWith("cartas-malaga");
		assertThat((String) JsonPath.read(body, "$.myRole")).isEqualTo("OWNER");

		// Mismo nombre: otro slug
		String second = AuthTestSupport.contentOf(send(owner, HttpMethod.POST, "/api/v1/shops",
				"{\"name\":\"Cartas Málaga\"}").getResponse());
		assertThat((String) JsonPath.read(second, "$.slug")).isNotEqualTo(slug);

		assertThat(send(owner, HttpMethod.GET, "/api/v1/me/shops", null)).bodyJson()
			.extractingPath("$[*].role")
			.asArray()
			.containsExactly("OWNER", "OWNER");

		// Página pública, sin sesión
		assertThat(mvc.get().uri("/api/v1/shops/" + slug).exchange()).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.name").isEqualTo("Cartas Málaga");
			assertThat(json).extractingPath("$.verified").isEqualTo(false);
		});

		// Equipo: un dependiente no edita ni gestiona el equipo; un extraño ni ve la tienda por id
		assertThat(send(owner, HttpMethod.PUT, "/api/v1/shops/" + id + "/members",
				"{\"username\":\"" + staff.username() + "\",\"role\":\"STAFF\"}")).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(staff, HttpMethod.PUT, "/api/v1/shops/" + id, "{\"name\":\"Otra\"}"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(staff, HttpMethod.PUT, "/api/v1/shops/" + id + "/members",
				"{\"username\":\"" + stranger.username() + "\",\"role\":\"STAFF\"}")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(stranger, HttpMethod.GET, "/api/v1/shops/" + id + "/members", null))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(staff, HttpMethod.GET, "/api/v1/shops/" + id + "/members", null)).bodyJson()
			.extractingPath("$[*].username")
			.asArray()
			.containsExactlyInAnyOrder(owner.username(), staff.username());

		// El encargado sí edita
		send(owner, HttpMethod.PUT, "/api/v1/shops/" + id + "/members",
				"{\"username\":\"" + staff.username() + "\",\"role\":\"MANAGER\"}");
		assertThat(send(staff, HttpMethod.PUT, "/api/v1/shops/" + id,
				"{\"name\":\"Cartas Málaga Centro\",\"website\":\"ftp://x\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(staff, HttpMethod.PUT, "/api/v1/shops/" + id, "{\"name\":\"Cartas Málaga Centro\"}"))
			.bodyJson()
			.extractingPath("$.name")
			.isEqualTo("Cartas Málaga Centro");

		// Siempre queda un propietario; cada uno puede salir
		assertThat(send(owner, HttpMethod.DELETE, "/api/v1/shops/" + id + "/members/" + owner.username(), null))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(send(staff, HttpMethod.DELETE, "/api/v1/shops/" + id + "/members/" + staff.username(), null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(staff, HttpMethod.GET, "/api/v1/me/shops", null)).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();

		// Menú de tienda para usuarios con sesión
		assertThat(send(owner, HttpMethod.GET, "/api/v1/me/navigation", null)).bodyJson()
			.extractingPath("$.shop[*].route")
			.asArray()
			.contains("/shop/:shop", "/shop/:shop/team");
		assertThat(mvc.get().uri("/api/v1/navigation/public").exchange()).bodyJson()
			.extractingPath("$.shop")
			.asArray()
			.isEmpty();
	}

	@Test
	void shopsAreLimitedPerOwner() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		for (int i = 0; i < 5; i++) {
			assertThat(send(owner, HttpMethod.POST, "/api/v1/shops", "{\"name\":\"Tienda " + i + "\"}"))
				.hasStatus(HttpStatus.CREATED);
		}
		assertThat(send(owner, HttpMethod.POST, "/api/v1/shops", "{\"name\":\"Una más\"}"))
			.hasStatus(HttpStatus.CONFLICT);
	}

	private MvcTestResult send(LoggedIn who, HttpMethod method, String uri, String json) {
		var request = mvc.method(method).uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
