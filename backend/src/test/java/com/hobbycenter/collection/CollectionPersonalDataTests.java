package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.BooleanSupplier;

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
import com.hobbycenter.identity.application.AccountService;
import com.jayway.jsonpath.JsonPath;

/** RGPD de Collection y Dashboard: exportación con títulos y borrado al anonimizar. */
@IntegrationTest
class CollectionPersonalDataTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	AccountService accounts;

	@Test
	void exportsAndErasesCollectionListsAndDashboards() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		String title = "Export Quest " + Long.toString(System.nanoTime(), 36);
		UUID item = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				VALUES (:id, '01900000-0000-7000-8000-000000000701', '01900000-0000-7000-8000-000000000702', 1,
				        :title, :slug, 'ADMIN', 'PUBLISHED')
				""").param("id", item).param("title", title).param("slug", "p-" + item).update();
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + item,
				"{\"inCollection\":true,\"notes\":\"Mi copia\",\"customAttributes\":{\"Edición\":\"Coleccionista\",\"Firmado\":true}}"))
			.bodyJson()
			.extractingPath("$.customAttributes.Edición")
			.isEqualTo("Coleccionista");
		String tooMany = java.util.stream.IntStream.range(0, 21).mapToObj(i -> "\"k" + i + "\":1")
			.collect(java.util.stream.Collectors.joining(",", "{\"inCollection\":true,\"customAttributes\":{", "}}"));
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + item, tooMany)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + item, "{\"inCollection\":true,\"notes\":\"Mi copia\"}")).hasStatusOk();
		String list = JsonPath.read(body(send(ana, "POST", "/api/v1/me/lists", "{\"name\":\"Para exportar\"}")), "$.id");
		assertThat(send(ana, "PUT", "/api/v1/me/lists/" + list + "/items/" + item, "{\"note\":\"top\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(ana, "POST", "/api/v1/me/dashboards", "{\"name\":\"Mi panel\"}")).hasStatus(HttpStatus.CREATED);

		assertThat(send(ana, "POST", "/api/v1/me/export", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.collection.items[0].title").isEqualTo(title);
			assertThat(json).extractingPath("$.collection.items[0].notes").isEqualTo("Mi copia");
			assertThat(json).extractingPath("$.collection.lists[0].name").isEqualTo("Para exportar");
			assertThat(json).extractingPath("$.collection.lists[0].items[0].note").isEqualTo("top");
			assertThat(json).extractingPath("$.dashboards.dashboards[*].name").asArray().contains("Mi panel");
		});

		String anaId = JsonPath.read(body(send(ana, "GET", "/api/v1/me", null)), "$.id");
		assertThat(send(ana, "DELETE", "/api/v1/me", "{\"password\":\"%s\"}".formatted(AuthTestSupport.PASSWORD)))
			.hasStatus(HttpStatus.NO_CONTENT);
		jdbc.sql("UPDATE users SET deleted_at = now() - interval '60 days' WHERE id = CAST(:id AS uuid)").param("id", anaId).update();
		accounts.anonymizeDeletedAccounts();
		await(() -> count("user_items", anaId) == 0 && count("user_lists", anaId) == 0 && count("dashboards", anaId) == 0
				&& count("user_hobbies", anaId) == 0);
	}

	private long count(String table, String userId) {
		return jdbc.sql("SELECT count(*) FROM " + table + " WHERE user_id = CAST(:id AS uuid)")
			.param("id", userId)
			.query(Long.class)
			.single();
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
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
		request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
