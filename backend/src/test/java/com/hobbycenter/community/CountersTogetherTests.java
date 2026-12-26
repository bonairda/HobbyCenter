package com.hobbycenter.community;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/** Cifras guardadas que cambian varias personas a la vez: miembros, votos y nota media (ADR-325). */
@IntegrationTest
class CountersTogetherTests {

	private static final int PEOPLE = 8;

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void nobodyIsLeftOutOfTheCount() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		List<LoggedIn> people = new ArrayList<>();
		for (int i = 0; i < PEOPLE; i++) {
			people.add(auth.registerVerifyAndLogin());
		}

		String community = body(send(admin, "POST", "/api/v1/communities",
				"{\"name\":\"A la vez " + admin.username() + "\",\"hobby\":\"gaming\",\"visibility\":\"PUBLIC\"}"));
		String slug = JsonPath.read(community, "$.slug");
		together(people, p -> assertThat(send(p, "POST", "/api/v1/communities/" + slug + "/membership", null)).hasStatus2xxSuccessful());
		assertThat(JsonPath.<Integer>read(body(send(admin, "GET", "/api/v1/communities/" + slug, null)), "$.memberCount"))
			.isEqualTo(PEOPLE + 1);

		String forum = JsonPath.read(community, "$.forums[0].id");
		String topic = JsonPath.read(body(send(admin, "POST", "/api/v1/forums/" + forum + "/topics",
				"{\"title\":\"¿Quién viene?\",\"body\":\"Votad\"}")), "$.id");
		String post = JsonPath.read(body(send(admin, "GET", "/api/v1/topics/" + topic, null)), "$.posts[0].id");
		together(people, p -> assertThat(send(p, "PUT", "/api/v1/posts/" + post + "/vote", "{\"value\":1}")).hasStatus2xxSuccessful());
		assertThat(jdbc.sql("SELECT score FROM posts WHERE id = CAST(:p AS uuid)").param("p", post).query(Integer.class).single())
			.isEqualTo(PEOPLE);

		String item = JsonPath.read(body(send(admin, "POST", "/api/v1/admin/items",
				"{\"hobby\":\"gaming\",\"type\":\"GAME\",\"title\":\"A la vez " + admin.username() + "\"}")), "$.id");
		together(people, p -> assertThat(send(p, "PUT", "/api/v1/items/" + item + "/reviews/me", "{\"rating\":8}")).hasStatus2xxSuccessful());
		assertThat(jdbc.sql("SELECT rating_count FROM items WHERE id = CAST(:i AS uuid)").param("i", item).query(Integer.class).single())
			.isEqualTo(PEOPLE);
	}

	/** Todas salen a la vez, no según se van creando los hilos. */
	private static void together(List<LoggedIn> people, Consumer<LoggedIn> run) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		try (var pool = Executors.newFixedThreadPool(people.size())) {
			List<Future<?>> all = new ArrayList<>();
			for (LoggedIn p : people) {
				all.add(pool.submit(() -> {
					start.await();
					run.accept(p);
					return null;
				}));
			}
			start.countDown();
			for (Future<?> f : all) {
				f.get();
			}
		}
	}

	private MvcTestResult send(LoggedIn who, String method, String path, String json) {
		var request = mvc.method(org.springframework.http.HttpMethod.valueOf(method)).uri(path)
			.header(HttpHeaders.AUTHORIZATION, who.bearer());
		return json == null ? request.exchange() : request.contentType(MediaType.APPLICATION_JSON).content(json).exchange();
	}

	private static String body(MvcTestResult result) throws Exception {
		return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
	}

}
