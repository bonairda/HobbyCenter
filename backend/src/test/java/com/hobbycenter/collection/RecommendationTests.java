package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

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

/** «Te puede interesar» (Fase 18, sin IA) y posibles duplicados para la revisión de propuestas. */
@IntegrationTest
class RecommendationTests {

	private static final String GAME_TYPE = "01900000-0000-7000-8000-000000000702";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void itemsFromSimilarCollectionsOwnedByAtLeastTwoPeople() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		String suffix = Long.toString(System.nanoTime(), 36);
		UUID x = game("Recomendado X " + suffix);
		UUID y = game("Recomendado Y " + suffix);
		UUID z = game("Recomendado Z " + suffix);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bea = auth.registerVerifyAndLogin();
		LoggedIn carla = auth.registerVerifyAndLogin();
		own(ana, x);
		own(bea, x);
		own(bea, y);
		own(carla, x);
		own(carla, y);
		own(carla, z);

		String body = mvc.get()
			.uri("/api/v1/me/recommendations?hobby=gaming")
			.header(HttpHeaders.AUTHORIZATION, ana.bearer())
			.exchange()
			.getResponse()
			.getContentAsString();
		List<String> ids = JsonPath.read(body, "$[*].id");
		// Y la tienen dos coleccionistas parecidos; Z solo una (no se propone); X ya es suya
		assertThat(ids).first().isEqualTo(y.toString());
		assertThat(ids).doesNotContain(z.toString(), x.toString());

		// «No me interesa»: no vuelve hasta que se deshace (ADR-328)
		String dismissed = "/api/v1/me/recommendations/" + y + "/dismissed";
		assertThat(mvc.put().uri(dismissed).header(HttpHeaders.AUTHORIZATION, ana.bearer())).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mvc.put().uri(dismissed).header(HttpHeaders.AUTHORIZATION, ana.bearer())).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mvc.put()
			.uri("/api/v1/me/recommendations/" + UUID.randomUUID() + "/dismissed")
			.header(HttpHeaders.AUTHORIZATION, ana.bearer())).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(mvc.get().uri("/api/v1/me/recommendations?hobby=gaming").header(HttpHeaders.AUTHORIZATION, ana.bearer()))
			.bodyJson()
			.extractingPath("$[*].id")
			.asArray()
			.doesNotContain(y.toString());
		assertThat(mvc.delete().uri(dismissed).header(HttpHeaders.AUTHORIZATION, ana.bearer())).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mvc.get().uri("/api/v1/me/recommendations?hobby=gaming").header(HttpHeaders.AUTHORIZATION, ana.bearer()))
			.bodyJson()
			.extractingPath("$[*].id")
			.asArray()
			.contains(y.toString());

		assertThat(mvc.get().uri("/api/v1/me/recommendations?hobby=gaming")).hasStatus(HttpStatus.UNAUTHORIZED);
		assertThat(mvc.get().uri("/api/v1/me/recommendations?hobby=nope").header(HttpHeaders.AUTHORIZATION, ana.bearer()))
			.hasStatus(HttpStatus.NOT_FOUND);
	}

	@Test
	void similarItemsForReview() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		String suffix = Long.toString(System.nanoTime(), 36);
		UUID original = game("Duplicado Galáctico " + suffix);
		UUID proposal = game("Duplicado Galactico " + suffix + " edición");
		game("Algo totalmente distinto " + suffix);

		String uri = "/api/v1/admin/items/" + proposal + "/similar";
		assertThat(mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, admin.bearer())).bodyJson()
			.extractingPath("$[*].id")
			.asArray()
			.contains(original.toString())
			.doesNotContain(proposal.toString());
		assertThat(mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, ana.bearer())).hasStatus(HttpStatus.FORBIDDEN);
	}

	private void own(LoggedIn who, UUID item) {
		assertThat(mvc.put()
			.uri("/api/v1/me/items/" + item)
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"inCollection\": true}")).hasStatusOk();
	}

	private UUID game(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes)
				VALUES (:id, '01900000-0000-7000-8000-000000000701', CAST(:type AS uuid), 1, :title, :slug, 'ADMIN', 'PUBLISHED', '{}')
				""").param("id", id).param("type", GAME_TYPE).param("title", title).param("slug", "r-" + id).update();
		return id;
	}

}
