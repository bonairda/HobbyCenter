package com.hobbycenter.news;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Fase 11: fuentes RSS/Atom contra un servidor falso, deduplicación, relación con items,
 * lectura pública, ocultar noticias y widget de noticias.
 */
@IntegrationTest
class NewsFlowTests {

	static HttpServer feeds;

	/** Respuestas completas (200) del feed con ETag; las 304 no cuentan. */
	static final java.util.concurrent.atomic.AtomicInteger etagHits = new java.util.concurrent.atomic.AtomicInteger();

	static final java.util.concurrent.atomic.AtomicInteger articleHits = new java.util.concurrent.atomic.AtomicInteger();

	/** Título único del item para que la relación no dependa de otros tests. */
	static final String GAME = "Zorblax Odyssey " + Long.toString(System.nanoTime(), 36);

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	org.springframework.scheduling.config.ScheduledTaskHolder scheduled;

	@BeforeAll
	static void startFeeds() throws IOException {
		feeds = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		feeds.createContext("/rss", ex -> reply(ex, 200, rss(), "application/rss+xml"));
		feeds.createContext("/atom", ex -> reply(ex, 200, atom(), "application/atom+xml"));
		feeds.createContext("/moved", ex -> {
			ex.getResponseHeaders().add("Location", "/atom");
			reply(ex, 301, "", "text/plain");
		});
		feeds.createContext("/broken", ex -> reply(ex, 500, "boom", "text/plain"));
		feeds.createContext("/html", ex -> reply(ex, 200, "<html><body>hola</body></html>", "text/html"));
		feeds.createContext("/etag", ex -> {
			if ("\"v1\"".equals(ex.getRequestHeaders().getFirst("If-None-Match"))) {
				reply(ex, 304, "", "application/rss+xml");
				return;
			}
			etagHits.incrementAndGet();
			ex.getResponseHeaders().add("ETag", "\"v1\"");
			reply(ex, 200, """
					<?xml version="1.0"?><rss version="2.0"><channel><title>Etag</title>
					<item><title>Retro news one</title><link>https://etag.example/one</link><guid>e1</guid></item>
					<item><title>Retro news two</title><link>https://etag.example/two</link><guid>e2</guid></item>
					</channel></rss>
					""", "application/rss+xml");
		});
		feeds.createContext("/plain", ex -> reply(ex, 200, """
				<?xml version="1.0"?><rss version="2.0"><channel><title>Plain</title>
				<item><title>Con foto en la web</title><link>%1$s/article</link></item>
				<item><title>Sin foto en la web</title><link>%1$s/broken</link></item>
				</channel></rss>
				""".formatted(base()), "application/rss+xml"));
		feeds.createContext("/article", ex -> {
			articleHits.incrementAndGet();
			reply(ex, 200, "<html><head><meta property=\"og:image\" content=\"https://img.example/article.jpg\"/></head>"
					+ " ".repeat(400_000) + "</html>", "text/html");
		});
		feeds.start();
	}

	@AfterAll
	static void stopFeeds() {
		feeds.stop(0);
	}

	@DynamicPropertySource
	static void props(DynamicPropertyRegistry registry) {
		registry.add("hobbycenter.news.allow-private-addresses", () -> "true");
		registry.add("hobbycenter.news.scheduler-initial-delay", () -> "1h");
	}

	static String base() {
		return "http://127.0.0.1:" + feeds.getAddress().getPort();
	}

	static String rss() {
		return """
				<?xml version="1.0" encoding="UTF-8"?>
				<rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/">
				  <channel>
				    <title>Gaming Daily</title>
				    <item>
				      <title>Anunciado %s para 2027 &amp; más</title>
				      <link>https://news.example/zorblax</link>
				      <guid isPermaLink="false">gd-1</guid>
				      <pubDate>Mon, 02 Nov 2026 10:00:00 GMT</pubDate>
				      <description>&lt;p&gt;Un &lt;b&gt;tráiler&lt;/b&gt; nuevo&amp;nbsp;y fecha.&lt;/p&gt;</description>
				      <enclosure url="https://img.example/zorblax.jpg" type="image/jpeg" length="1"/>
				    </item>
				    <item>
				      <title>Rumores de una nueva consola</title>
				      <link>https://news.example/consola</link>
				      <pubDate>Sun, 01 Nov 2026 09:00:00 +0100</pubDate>
				      <content:encoded><![CDATA[<p><img src="https://img.example/consola.png"/>Más detalles</p>]]></content:encoded>
				    </item>
				    <item>
				      <title>Sin enlace: se descarta</title>
				    </item>
				  </channel>
				</rss>
				""".formatted(GAME);
	}

	static String atom() {
		return """
				<?xml version="1.0" encoding="utf-8"?>
				<feed xmlns="http://www.w3.org/2005/Atom">
				  <title>Indie Feed</title>
				  <entry>
				    <title>Rumores de una nueva consola (otra fuente)</title>
				    <link rel="alternate" href="https://news.example/consola"/>
				    <id>urn:indie:1</id>
				    <updated>2026-11-01T12:00:00Z</updated>
				  </entry>
				  <entry>
				    <title type="html">Entrevista &lt;em&gt;indie&lt;/em&gt;</title>
				    <link href="https://indie.example/entrevista"/>
				    <id>urn:indie:2</id>
				    <published>2026-10-30T08:00:00Z</published>
				    <summary>Hablamos con el estudio.</summary>
				  </entry>
				</feed>
				""";
	}

	@Test
	void sourcesImportDeduplicateRelateHideAndWidget() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		UUID item = gameItem();

		// Alta de fuentes: solo con news.manage y con datos válidos
		String rss = "{\"name\":\"Gaming Daily\",\"url\":\"%s/rss\",\"hobby\":\"gaming\",\"language\":\"es\"}".formatted(base());
		assertThat(send(ana, "POST", "/api/v1/admin/news-sources", rss)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "POST", "/api/v1/admin/news-sources",
				"{\"name\":\"X\",\"url\":\"ftp://x\",\"hobby\":\"gaming\"}")).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, "POST", "/api/v1/admin/news-sources",
				"{\"name\":\"X\",\"url\":\"https://x.example\",\"hobby\":\"gaming\",\"fetchIntervalMinutes\":5}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		MvcTestResult created = send(admin, "POST", "/api/v1/admin/news-sources", rss);
		assertThat(created).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.fetchIntervalMinutes").isEqualTo(60);
			assertThat(json).extractingPath("$.active").isEqualTo(true);
			assertThat(json).extractingPath("$.hobby").isEqualTo("gaming");
		});
		String rssId = JsonPath.read(body(created), "$.id");
		assertThat(send(admin, "POST", "/api/v1/admin/news-sources", rss)).hasStatus(HttpStatus.CONFLICT);

		// Importación: entradas válidas y deduplicación al repetir
		assertThat(send(admin, "POST", "/api/v1/admin/news-sources/" + rssId + "/fetch", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.read").isEqualTo(2);
				assertThat(json).extractingPath("$.created").isEqualTo(2);
			});
		assertThat(send(admin, "POST", "/api/v1/admin/news-sources/" + rssId + "/fetch", null)).bodyJson()
			.extractingPath("$.created")
			.isEqualTo(0);

		// Atom (tras una redirección): la URL repetida de otra fuente no se duplica
		String atomId = JsonPath.read(body(send(admin, "POST", "/api/v1/admin/news-sources",
				"{\"name\":\"Indie Feed\",\"url\":\"%s/moved\",\"hobby\":\"gaming\",\"language\":\"en\"}".formatted(base()))),
				"$.id");
		assertThat(send(admin, "POST", "/api/v1/admin/news-sources/" + atomId + "/fetch", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.read").isEqualTo(2);
				assertThat(json).extractingPath("$.created").isEqualTo(1);
			});

		// Todas de una vez (ADR-318): ya estaban leídas
		assertThat(send(admin, "POST", "/api/v1/admin/news-sources/fetch", null)).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.sources").asNumber().satisfies(n -> assertThat(n.intValue()).isGreaterThanOrEqualTo(2));
				assertThat(json).extractingPath("$.failed").asArray().doesNotContain("Indie Feed");
			});

		// Lectura pública por hobby: más recientes primero, texto limpio, imagen y item relacionado
		String page = body(send(null, "GET", "/api/v1/news?hobby=gaming&size=50", null));
		List<String> titles = JsonPath.read(page, "$.content[*].title");
		assertThat(titles).containsSubsequence("Anunciado " + GAME + " para 2027 & más", "Rumores de una nueva consola",
				"Entrevista indie");
		assertThat(titles).doesNotContain("Rumores de una nueva consola (otra fuente)", "Sin enlace: se descarta");
		String first = "$.content[?(@.url == 'https://news.example/zorblax')]";
		assertThat(JsonPath.<List<String>>read(page, first + ".summary")).containsExactly("Un tráiler nuevo y fecha.");
		assertThat(JsonPath.<List<String>>read(page, first + ".imageUrl")).containsExactly("https://img.example/zorblax.jpg");
		assertThat(JsonPath.<List<String>>read(page, first + ".source")).containsExactly("Gaming Daily");
		assertThat(JsonPath.<List<String>>read(page, first + ".items[0].title")).containsExactly(GAME);
		assertThat(JsonPath.<List<String>>read(page, first + ".items[0].hobby")).containsExactly("gaming");
		assertThat(JsonPath.<List<String>>read(page, "$.content[?(@.url == 'https://news.example/consola')].imageUrl"))
			.containsExactly("https://img.example/consola.png");
		assertThat(JsonPath.<List<String>>read(page, "$.content[?(@.url == 'https://indie.example/entrevista')].language"))
			.containsExactly("en");

		// Por item: solo la que lo menciona
		assertThat(send(null, "GET", "/api/v1/news?item=" + item, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.totalElements").isEqualTo(1);
			assertThat(json).extractingPath("$.content[0].url").isEqualTo("https://news.example/zorblax");
		});
		assertThat(send(null, "GET", "/api/v1/news?hobby=no-existe", null)).hasStatus(HttpStatus.NOT_FOUND);

		// Fuente que falla: se guarda el error
		String brokenId = JsonPath.read(body(send(admin, "POST", "/api/v1/admin/news-sources",
				"{\"name\":\"Rota\",\"url\":\"%s/broken\",\"hobby\":\"gaming\"}".formatted(base()))), "$.id");
		assertThat(send(admin, "POST", "/api/v1/admin/news-sources/" + brokenId + "/fetch", null)).bodyJson()
			.extractingPath("$.error")
			.isEqualTo("HTTP 500");
		String htmlId = JsonPath.read(body(send(admin, "POST", "/api/v1/admin/news-sources",
				"{\"name\":\"HTML\",\"url\":\"%s/html\",\"hobby\":\"gaming\"}".formatted(base()))), "$.id");
		assertThat(send(admin, "POST", "/api/v1/admin/news-sources/" + htmlId + "/fetch", null)).bodyJson()
			.extractingPath("$.error")
			.asString()
			.startsWith("Not an RSS or Atom feed");
		assertThat(send(admin, "GET", "/api/v1/admin/news-sources", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[?(@.id == '" + brokenId + "')].lastError").asArray().containsExactly("HTTP 500");
			assertThat(json).extractingPath("$[?(@.id == '" + rssId + "')].newsCount").asArray().containsExactly(2);
		});

		// Widget «Noticias»: ana sigue Videojuegos al añadir el juego a su colección
		assertThat(send(ana, "PUT", "/api/v1/me/items/" + item, "{\"inCollection\":true}")).hasStatusOk();
		assertThat(send(ana, "POST", "/api/v1/me/widgets/preview", "{\"widget\":\"NEWS\",\"config\":{\"limit\":2}}"))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.state").isEqualTo("OK");
				assertThat(json).extractingPath("$.news.length()").isEqualTo(2);
				assertThat(json).extractingPath("$.news[0].hobby").isEqualTo("gaming");
			});

		// Ocultar una noticia (moderación de la plataforma)
		String hidden = JsonPath.<List<String>>read(page, first + ".id").getFirst();
		assertThat(send(ana, "DELETE", "/api/v1/admin/news/" + hidden, null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "DELETE", "/api/v1/admin/news/" + hidden, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(null, "GET", "/api/v1/news?item=" + item, null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);
		// Al volver a importar no reaparece
		send(admin, "POST", "/api/v1/admin/news-sources/" + rssId + "/fetch", null);
		assertThat(send(null, "GET", "/api/v1/news?item=" + item, null)).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);

		// Borrar una fuente borra sus noticias
		assertThat(send(admin, "DELETE", "/api/v1/admin/news-sources/" + atomId, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(JsonPath.<List<String>>read(body(send(null, "GET", "/api/v1/news?hobby=gaming&size=50", null)),
				"$.content[*].title")).doesNotContain("Entrevista indie");
	}

	@Test
	void conditionalRequestsLanguageFilterAndManualLinks() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		String id = JsonPath.read(body(send(admin, "POST", "/api/v1/admin/news-sources",
				"{\"name\":\"Retro EN\",\"url\":\"%s/etag\",\"hobby\":\"gaming\",\"language\":\"en\"}".formatted(base()))),
				"$.id");

		// La segunda descarga envía el ETag y el feed responde 304: no se descarga ni se procesa
		assertThat(send(admin, "POST", "/api/v1/admin/news-sources/" + id + "/fetch", null)).bodyJson()
			.extractingPath("$.read")
			.isEqualTo(2);
		assertThat(send(admin, "POST", "/api/v1/admin/news-sources/" + id + "/fetch", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.read").isEqualTo(0);
			assertThat(json).extractingPath("$.error").isNull();
		});
		assertThat(etagHits.get()).isEqualTo(1);

		// Filtro por idioma
		String english = body(send(null, "GET", "/api/v1/news?hobby=gaming&language=en&size=50", null));
		assertThat(JsonPath.<List<String>>read(english, "$.content[*].language")).isNotEmpty().allMatch("en"::equals);
		assertThat(JsonPath.<List<String>>read(english, "$.content[*].title")).contains("Retro news one");
		assertThat(send(null, "GET", "/api/v1/news?language=xx", null)).hasStatus(HttpStatus.BAD_REQUEST);

		// Relación manual con un item del hobby (y quitarla)
		UUID item = gameItem();
		String news = JsonPath.<List<String>>read(english, "$.content[?(@.title == 'Retro news one')].id").getFirst();
		assertThat(send(admin, "PUT", "/api/v1/admin/news/" + news + "/items/" + item, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(null, "GET", "/api/v1/news?item=" + item, null)).bodyJson()
			.extractingPath("$.content[*].title")
			.asArray()
			.contains("Retro news one");
		assertThat(send(admin, "DELETE", "/api/v1/admin/news/" + news + "/items/" + item, null)).hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(null, "GET", "/api/v1/news?item=" + item, null)).bodyJson()
			.extractingPath("$.content[*].title")
			.asArray()
			.doesNotContain("Retro news one");
		assertThat(send(admin, "PUT", "/api/v1/admin/news/" + news + "/items/" + UUID.randomUUID(), null))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
	}

	/** ADR-363: sin foto en el feed, la de su artículo; se mira una sola vez. */
	@Test
	void newsWithoutAPhotoTakeTheOneOfTheirArticle() {
		LoggedIn admin = new AuthTestSupport(mvc, mail).admin(jdbc);
		String id = JsonPath.read(body(send(admin, "POST", "/api/v1/admin/news-sources",
				"{\"name\":\"Plain\",\"url\":\"%s/plain\",\"hobby\":\"gaming\"}".formatted(base()))), "$.id");
		send(admin, "POST", "/api/v1/admin/news-sources/" + id + "/fetch", null);
		// Lo que dejan otros tests no cuenta aquí
		jdbc.sql("UPDATE news SET image_checked_at = now() WHERE source_id <> :s").param("s", UUID.fromString(id)).update();
		jdbc.sql("UPDATE news_sources SET last_fetched_at = now()").update();
		// El mismo trabajo que se lanza cada minuto
		Runnable tick = scheduled.getScheduledTasks()
			.stream()
			.map(t -> t.getTask())
			.filter(t -> t.toString().endsWith("NewsScheduler.tick"))
			.findFirst()
			.orElseThrow()
			.getRunnable();
		tick.run();
		tick.run();
		String page = body(send(null, "GET", "/api/v1/news?hobby=gaming&size=50", null));
		assertThat(JsonPath.<List<String>>read(page, "$.content[?(@.title == 'Con foto en la web')].imageUrl"))
			.containsExactly("https://img.example/article.jpg");
		assertThat(jdbc.sql("SELECT count(*) FROM news WHERE source_id = :s AND image_checked_at IS NOT NULL")
			.param("s", UUID.fromString(id)).query(Long.class).single()).isEqualTo(2);
		assertThat(articleHits.get()).isEqualTo(1);
	}

	/** Juego publicado de Videojuegos cuyo título aparece en una noticia. */
	private UUID gameItem() {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				VALUES (:id, '01900000-0000-7000-8000-000000000701', '01900000-0000-7000-8000-000000000702', 1,
				        :title, :slug, 'ADMIN', 'PUBLISHED')
				""").param("id", id).param("title", GAME).param("slug", "zorblax-" + id).update();
		return id;
	}

	private static void reply(HttpExchange ex, int status, String body, String type) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().add("Content-Type", type);
		ex.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
		if (bytes.length > 0) {
			ex.getResponseBody().write(bytes);
		}
		ex.close();
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
			default -> mvc.get().uri(uri);
		};
		if (who != null) {
			request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		}
		request.header(HttpHeaders.ACCEPT_LANGUAGE, "es");
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
