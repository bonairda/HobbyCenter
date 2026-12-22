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

/** ADR-163: cada tipo de contenido, con sus estados y sus nombres; un anime no se «juega». */
@IntegrationTest
class TrackingStatesByTypeTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	CollectionInsights insights;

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

	/** ADR-172: el widget de «Jugando» no enseña un anime, aunque los dos estén en curso. */
	@Test
	void aStatusWidgetOnlyShowsItsOwnState() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID me = jdbc.sql("SELECT id FROM users WHERE username = :n").param("n", ana.username()).query(UUID.class).single();
		UUID game = item("gaming", "GAME", "Un juego");
		UUID anime = item("anime-manga", "ANIME", "Un anime");
		UUID manga = item("anime-manga", "MANGA", "Un manga");
		UUID series = item("screen", "SERIES", "Una serie");
		assertThat(patch(ana, game, "{\"trackingStatus\":\"PLAYING\"}")).hasStatusOk();
		assertThat(patch(ana, anime, "{\"trackingStatus\":\"IN_PROGRESS\"}")).hasStatusOk();
		assertThat(patch(ana, manga, "{\"trackingStatus\":\"IN_PROGRESS\"}")).hasStatusOk();
		assertThat(patch(ana, series, "{\"trackingStatus\":\"WATCHING\"}")).hasStatusOk();

		String states = AuthTestSupport
			.contentOf(get(ana, "/api/v1/widgets/tracking-states").getResponse());
		java.util.List<String> names = com.jayway.jsonpath.JsonPath.read(states, "$[*].label");
		// «En curso» puede salir: es el de un hobby sin nombres propios (otras pruebas crean alguno)
		assertThat(names).doesNotHaveDuplicates().contains("Jugando", "Viendo", "Leyendo");

		assertThat(insights.entries(me, null, CollectionInsights.Kind.TRACKING, "PLAYING",
				10, false)).extracting("title").containsExactly("Un juego");
		String watching = com.jayway.jsonpath.JsonPath
			.<java.util.List<String>>read(states, "$[?(@.label == 'Viendo')].code")
			.getFirst();
		// Lo mismo se llame como se llame su código: una serie y un anime se ven
		assertThat(insights.entries(me, null, CollectionInsights.Kind.TRACKING, watching,
				10, false)).extracting("title").containsExactlyInAnyOrder("Un anime", "Una serie");
		// Sin elegir estado, todo lo que está en curso, lo llame como lo llame cada hobby (ADR-180)
		assertThat(insights.entries(me, null, CollectionInsights.Kind.TRACKING, null, 10, false)).extracting("title")
			.containsExactlyInAnyOrder("Un juego", "Un anime", "Un manga", "Una serie");
		assertThat(insights.namedCounts(me, null, null, false)).extracting(c -> c.label().get("es") + " " + c.count())
			.containsExactlyInAnyOrder("Jugando 1", "Viendo 2", "Leyendo 1");
	}

	private UUID item(String hobby, String type, String title) {
		UUID id = UUID.randomUUID();
		assertThat(jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED'
				FROM content_types t JOIN hobbies h ON h.id = t.hobby_id WHERE h.slug = :hobby AND t.code = :type
				""")
			.param("id", id)
			.param("title", title)
			.param("slug", "widget-" + id)
			.param("hobby", hobby)
			.param("type", type)
			.update()).isEqualTo(1);
		return id;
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
