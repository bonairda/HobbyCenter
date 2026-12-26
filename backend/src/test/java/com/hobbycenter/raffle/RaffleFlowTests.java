package com.hobbycenter.raffle;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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

/** Sorteos (ADR-323): a quién le salen, apuntarse, sacar los ganadores y el menú. */
@IntegrationTest
class RaffleFlowTests {

	private static final String ADMIN = "/api/v1/admin/raffles";

	private static final String MINE = "/api/v1/raffles";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	private AuthTestSupport auth;

	private LoggedIn admin;

	private final String tag = "Sorteo " + UUID.randomUUID();

	@BeforeEach
	void setUp() {
		auth = new AuthTestSupport(mvc, mail);
		admin = auth.admin(jdbc);
	}

	@AfterEach
	void clean() {
		jdbc.sql("DELETE FROM raffles WHERE title_i18n ->> 'es' = :t").param("t", tag).update();
	}

	@Test
	void showsOnlyToItsAudienceAndDrawsOnce() {
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		jdbc.sql("UPDATE user_settings SET language = 'en' WHERE user_id = :u").param("u", id(ana)).update();

		// Sin publicar no lo ve nadie, ni sale en el menú
		String draft = body(tag, "\"published\":false");
		String raffle = JsonPath.read(content(send(admin, HttpMethod.POST, ADMIN, draft)), "$.id");
		assertThat(content(send(ana, HttpMethod.GET, MINE, null))).doesNotContain(raffle);
		assertThat(send(ana, HttpMethod.PUT, MINE + "/" + raffle + "/entry", null)).hasStatus(HttpStatus.NOT_FOUND);

		// Publicado para quien usa inglés: Ana sí, Bob no
		send(admin, HttpMethod.PUT, ADMIN + "/" + raffle,
				body(tag, "\"published\":true,\"segments\":[{\"key\":\"LANGUAGE\",\"param\":\"en\"},{\"key\":\"ACTIVE\",\"param\":\"7\"}]"));
		assertThat(content(send(ana, HttpMethod.GET, MINE + "/popup", null))).contains(raffle);
		assertThat(content(send(ana, HttpMethod.GET, "/api/v1/me/navigation", null))).contains("\"/raffles\"");
		assertThat(content(send(bob, HttpMethod.GET, MINE + "/popup", null))).doesNotContain(raffle);
		assertThat(content(send(bob, HttpMethod.GET, "/api/v1/me/navigation", null))).doesNotContain("\"/raffles\"");
		assertThat(send(bob, HttpMethod.PUT, MINE + "/" + raffle + "/entry", null)).hasStatus(HttpStatus.NOT_FOUND);

		// La ventana sale una sola vez; el sorteo sigue en su página
		assertThat(send(ana, HttpMethod.POST, MINE + "/" + raffle + "/seen", null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(content(send(ana, HttpMethod.GET, MINE + "/popup", null))).doesNotContain(raffle);
		assertThat(send(ana, HttpMethod.PUT, MINE + "/" + raffle + "/entry", null)).bodyJson()
			.extractingPath("$.entered")
			.isEqualTo(true);
		assertThat(send(ana, HttpMethod.PUT, MINE + "/" + raffle + "/entry", null)).bodyJson()
			.extractingPath("$.entries")
			.isEqualTo(1);

		// No se sortea antes de terminar, ni dos veces
		assertThat(send(admin, HttpMethod.POST, ADMIN + "/" + raffle + "/draw", null)).hasStatus(HttpStatus.CONFLICT);
		jdbc.sql("UPDATE raffles SET starts_at = now() - interval '2 days', ends_at = now() - interval '1 minute' WHERE id = :id")
			.param("id", UUID.fromString(raffle))
			.update();
		assertThat(send(bob, HttpMethod.POST, ADMIN + "/" + raffle + "/draw", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, HttpMethod.POST, ADMIN + "/" + raffle + "/draw", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.state").isEqualTo("DRAWN");
			assertThat(json).extractingPath("$.winners.length()").isEqualTo(1);
		});
		assertThat(send(admin, HttpMethod.POST, ADMIN + "/" + raffle + "/draw", null)).hasStatus(HttpStatus.CONFLICT);
		assertThat(send(ana, HttpMethod.DELETE, MINE + "/" + raffle + "/entry", null)).hasStatus(HttpStatus.CONFLICT);
		assertThat(send(ana, HttpMethod.GET, MINE, null)).bodyJson()
			.extractingPath("$[?(@.id == '" + raffle + "')].won")
			.asArray()
			.containsExactly(true);
	}

	@Test
	void rejectsUnsafeLinksUnknownGroupsAndOutsiders() {
		for (String link : new String[] { "javascript:alert(1)", "//otra.web", "http://otra.web" }) {
			assertThat(send(admin, HttpMethod.POST, ADMIN, body(tag, "\"link\":\"" + link + "\"")))
				.hasStatus(HttpStatus.BAD_REQUEST);
		}
		assertThat(send(admin, HttpMethod.POST, ADMIN, body(tag, "\"segments\":[{\"key\":\"NADIE\"}]")))
			.hasStatus(HttpStatus.BAD_REQUEST);
		LoggedIn ana = auth.registerVerifyAndLogin();
		assertThat(send(ana, HttpMethod.POST, ADMIN, body(tag, "\"prizes\":1"))).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(mvc.get().uri(MINE).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
	}

	private static String body(String title, String more) {
		return "{\"title\":{\"es\":\"%s\"},\"text\":{\"es\":\"Un premio\"},\"endsAt\":\"%s\",%s}".formatted(title,
				Instant.now().plus(2, ChronoUnit.DAYS), more);
	}

	private static UUID id(LoggedIn who) {
		return UUID.fromString(JsonPath.read(new String(java.util.Base64.getUrlDecoder().decode(who.accessToken().split("\\.")[1])), "$.sub"));
	}

	private static String content(MvcTestResult r) {
		return AuthTestSupport.contentOf(r.getResponse());
	}

	private MvcTestResult send(LoggedIn as, HttpMethod method, String uri, String body) {
		var request = mvc.method(method).uri(uri).header("Authorization", as.bearer());
		return (body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body)).exchange();
	}

}
