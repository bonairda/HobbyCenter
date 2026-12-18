package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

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

/** ADR-162: cada tipo de contenido, con sus estados y sus nombres; un anime no se «juega». */
@IntegrationTest
class TrackingStatesByTypeTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void animeAndMangaHaveTheirOwnNames() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		assertThat(get(ana, "/api/v1/hobbies/anime-manga/tracking-states?type=ANIME")).bodyJson()
			.extractingPath("$[?(@.code == 'IN_PROGRESS')].label")
			.asArray()
			.containsExactly("Viendo");
		assertThat(get(ana, "/api/v1/hobbies/anime-manga/tracking-states?type=MANGA")).bodyJson()
			.extractingPath("$[?(@.code == 'COMPLETED')].label")
			.asArray()
			.containsExactly("Leído");
		// Sin tipo, el nombre común
		assertThat(get(ana, "/api/v1/hobbies/anime-manga/tracking-states")).bodyJson()
			.extractingPath("$[?(@.code == 'IN_PROGRESS')].label")
			.asArray()
			.containsExactly("En curso");
	}

	@Test
	void aStateOfAnotherHobbyIsRefused() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID anime = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, 'Un anime', :slug, 'ADMIN', 'PUBLISHED'
				FROM content_types t JOIN hobbies h ON h.id = t.hobby_id WHERE h.slug = 'anime-manga' AND t.code = 'ANIME'
				""").param("id", anime).param("slug", "estado-" + anime).update();
		assertThat(patch(ana, anime, "{\"trackingStatus\":\"PLAYING\"}")).hasStatus(400);
		assertThat(patch(ana, anime, "{\"trackingStatus\":\"IN_PROGRESS\"}")).hasStatusOk();
	}

	private MvcTestResult get(LoggedIn who, String uri) {
		return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer()).header("Accept-Language", "es").exchange();
	}

	private MvcTestResult patch(LoggedIn who, UUID item, String body) {
		return mvc.patch()
			.uri("/api/v1/me/items/" + item)
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)
			.exchange();
	}

}
