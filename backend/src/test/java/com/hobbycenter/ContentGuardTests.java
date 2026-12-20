package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/** Antispam y revisión preventiva de las cuentas nuevas (ADR-084). */
@IntegrationTest
class ContentGuardTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	CacheManager caches;

	@AfterEach
	void restoreSettings() {
		setting("moderation.blocked_domains", "[]");
		setting("moderation.new_account_hourly_limits",
				"{\"POST\": 10, \"COMMENT\": 20, \"REVIEW\": 10, \"LISTING\": 5, \"REPLY\": 20, \"MESSAGE\": 30}");
	}

	@Test
	void newAccountsAreReviewedLimitedAndBlockedDomainsRejected() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn veteran = auth.registerVerifyAndLogin();
		jdbc.sql("UPDATE users SET created_at = now() - interval '30 days' WHERE username = :u")
			.param("u", veteran.username())
			.update();
		String slug = JsonPath.read(body(send(admin, "POST", "/api/v1/communities",
				"{\"name\":\"Guardia %s\",\"visibility\":\"PUBLIC\"}".formatted(UUID.randomUUID().toString().substring(0, 6)))),
				"$.slug");
		String forum = JsonPath.read(body(send(admin, "GET", "/api/v1/communities/" + slug, null)), "$.forums[0].id");
		send(ana, "POST", "/api/v1/communities/" + slug + "/membership", null);
		send(veteran, "POST", "/api/v1/communities/" + slug + "/membership", null);

		// Primera aportación de una cuenta nueva: se publica y entra en la revisión preventiva
		String topic = topic(ana, forum, "Hola a todos", "Soy nueva por aquí");
		assertThat(topic).isNotNull();
		List<String> details = automaticDetails(ana);
		assertThat(details).hasSize(1);
		assertThat(details.getFirst()).contains("Aportación 1 de 3");

		// Un acortador de enlaces manda a revisión también a una cuenta veterana
		String reply = JsonPath.read(body(send(veteran, "POST", "/api/v1/topics/" + topic + "/posts",
				"{\"body\":\"Mira esto https://bit.ly/abc123\"}")), "$.id");
		assertThat(jdbc.sql("SELECT reason || '|' || details FROM reports WHERE automatic AND target_id = CAST(:id AS uuid)")
			.param("id", reply)
			.query(String.class)
			.single()).startsWith("SPAM|").contains("bit.ly");
		// Sin enlaces raros, la veterana no pasa por revisión
		String clean = JsonPath.read(body(send(veteran, "POST", "/api/v1/topics/" + topic + "/posts",
				"{\"body\":\"Bienvenida\"}")), "$.id");
		assertThat(jdbc.sql("SELECT count(*) FROM reports WHERE target_id = CAST(:id AS uuid)")
			.param("id", clean)
			.query(Long.class)
			.single()).isZero();

		// Dominio bloqueado: rechazado para todos
		setting("moderation.blocked_domains", "[\"casino-falso.example\"]");
		assertThat(send(veteran, "POST", "/api/v1/topics/" + topic + "/posts",
				"{\"body\":\"Gana dinero en https://www.promo.casino-falso.example/x\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
			.bodyJson()
			.extractingPath("$.type")
			.asString()
			.endsWith("content-blocked");

		// Cuenta nueva: demasiados enlaces y límite por hora
		assertThat(send(ana, "POST", "/api/v1/topics/" + topic + "/posts",
				"{\"body\":\"a.example https://a.example https://b.example https://c.example https://d.example\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		setting("moderation.new_account_hourly_limits", "{\"POST\": 2}");
		assertThat(send(ana, "POST", "/api/v1/topics/" + topic + "/posts", "{\"body\":\"Dos\"}")).hasStatus(HttpStatus.CREATED);
		assertThat(send(ana, "POST", "/api/v1/topics/" + topic + "/posts", "{\"body\":\"Tres\"}"))
			.hasStatus(HttpStatus.TOO_MANY_REQUESTS)
			.bodyJson()
			.extractingPath("$.type")
			.asString()
			.endsWith("new-account-limit");

		// Moderación ve la cola preventiva aparte y la resuelve como siempre
		assertThat(send(admin, "GET", "/api/v1/admin/reports?automatic=true&size=100", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.content[*].automatic").asArray().containsOnly(true);
				assertThat(json).extractingPath("$.content[*].targetAuthor").asArray().contains(ana.username());
			});
		// Cada hobby, los suyos (ADR-192): una comunidad sin hobby queda en «general» y, con él, en el suyo
		String queue = "/api/v1/admin/reports?automatic=true&size=100&hobby=";
		assertThat(send(admin, "GET", queue + "general", null)).bodyJson()
			.extractingPath("$.content[*].targetId")
			.asArray()
			.contains(reply);
		jdbc.sql("""
				UPDATE communities SET hobby_id = (SELECT id FROM hobbies WHERE slug = 'gaming')
				WHERE id = (SELECT f.community_id FROM posts p JOIN topics t ON t.id = p.topic_id
				            JOIN forums f ON f.id = t.forum_id WHERE p.id = CAST(:id AS uuid))
				""").param("id", reply).update();
		jdbc.sql("UPDATE reports SET hobby_known = false WHERE target_id = CAST(:id AS uuid)").param("id", reply).update();
		assertThat(send(admin, "GET", "/api/v1/admin/reports/counts?automatic=true", null)).bodyJson()
			.extractingPath("$[*].hobby")
			.asArray()
			.contains("gaming");
		assertThat(send(admin, "GET", queue + "gaming", null)).bodyJson()
			.extractingPath("$.content[*].targetId")
			.asArray()
			.contains(reply);
		assertThat(send(admin, "GET", queue + "general", null)).bodyJson()
			.extractingPath("$.content[*].targetId")
			.asArray()
			.doesNotContain(reply);
		String reportId = jdbc.sql("SELECT id::text FROM reports WHERE automatic AND target_id = CAST(:id AS uuid)")
			.param("id", reply)
			.query(String.class)
			.single();
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + reportId + "/resolve",
				"{\"resolution\":\"Spam\",\"removeContent\":true}")).hasStatus(HttpStatus.NO_CONTENT);
		// Quien modera no tiene límites ni revisión
		long before = jdbc.sql("SELECT count(*) FROM reports WHERE automatic").query(Long.class).single();
		send(admin, "POST", "/api/v1/topics/" + topic + "/posts", "{\"body\":\"Nota de moderación https://bit.ly/x\"}");
		assertThat(jdbc.sql("SELECT count(*) FROM reports WHERE automatic").query(Long.class).single()).isEqualTo(before);
	}

	private String topic(LoggedIn who, String forum, String title, String text) {
		MvcTestResult r = send(who, "POST", "/api/v1/forums/" + forum + "/topics",
				"{\"title\":\"%s\",\"body\":\"%s\"}".formatted(title, text));
		assertThat(r).hasStatus(HttpStatus.CREATED);
		return JsonPath.read(body(r), "$.id");
	}

	private List<String> automaticDetails(LoggedIn author) {
		return jdbc.sql("""
				SELECT r.details FROM reports r JOIN posts p ON p.id = r.target_id
				JOIN users u ON u.id = p.author_id WHERE r.automatic AND u.username = :u
				""").param("u", author.username()).query(String.class).list();
	}

	private void setting(String key, String json) {
		jdbc.sql("UPDATE system_settings SET value = CAST(:v AS jsonb) WHERE key = :k").param("k", key).param("v", json).update();
		caches.getCacheNames().forEach(name -> caches.getCache(name).clear());
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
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
