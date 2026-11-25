package com.hobbycenter.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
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
import com.hobbycenter.entitlements.EntitlementService;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Ayudas de IA (Fase 18): solo Premium, proveedor configurable sin código (Claude con el SDK
 * oficial o uno compatible con OpenAI), límite diario, presupuesto, autocompletar fichas y
 * resúmenes de noticias guardados. Los proveedores son servidores falsos.
 */
@IntegrationTest
class AiAssistTests {

	static final HttpServer FAKE;

	static final List<String> REQUESTS = new CopyOnWriteArrayList<>();

	static final AtomicInteger CALLS = new AtomicInteger();

	/** Respuesta que devuelve el modelo falso (JSON en texto). */
	static volatile String answer = "{}";

	static {
		try {
			FAKE = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			FAKE.createContext("/v1/messages", ex -> {
				String body = read(ex);
				REQUESTS.add("anthropic auth=" + ex.getRequestHeaders().getFirst("Authorization") + " " + body);
				CALLS.incrementAndGet();
				String json = """
						{"id": "msg_1", "type": "message", "role": "assistant", "model": "claude-haiku-5-5",
						 "content": [{"type": "text", "text": %s}], "stop_reason": "end_turn", "stop_sequence": null,
						 "usage": {"input_tokens": 1000, "output_tokens": 200}}
						""".formatted(quote(answer));
				send(ex, json);
			});
			FAKE.createContext("/openai/chat/completions", ex -> {
				String body = read(ex);
				REQUESTS.add("openai auth=" + ex.getRequestHeaders().getFirst("Authorization") + " " + body);
				CALLS.incrementAndGet();
				String json = """
						{"id": "c1", "choices": [{"index": 0, "finish_reason": "stop",
						  "message": {"role": "assistant", "content": %s, "refusal": null}}],
						 "usage": {"prompt_tokens": 500, "completion_tokens": 100}}
						""".formatted(quote(answer));
				send(ex, json);
			});
			FAKE.start();
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	EntitlementService entitlements;

	@AfterEach
	void reset() {
		// Sin clave: las ayudas vuelven a no estar disponibles para el resto de tests
		jdbc.sql("""
				UPDATE ai_settings SET provider = 'ANTHROPIC', base_url = NULL, model = 'claude-haiku-5-5', api_key = NULL,
				  monthly_budget_usd = 20, features = '["AUTOCOMPLETE", "NEWS_SUMMARY"]'
				""").update();
		jdbc.sql("DELETE FROM ai_usage").update();
	}

	@Test
	void premiumUsersFillItemsWithClaudeAndAdminsCanSwitchProvider() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn free = auth.registerVerifyAndLogin();
		LoggedIn premium = premium(auth, 3);
		String request = """
				{"hobby": "gaming", "type": "GAME", "title": "Hollow Knight", "description": "Metroidvania de Team Cherry"}
				""";

		// Sin configurar: no hay funciones disponibles
		assertThat(mvc.get().uri("/api/v1/ai/status")).bodyJson().extractingPath("$.features").asArray().isEmpty();
		assertThat(send(premium, "POST", "/api/v1/items/ai/suggest", request)).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);

		// Configuración: Claude Haiku 5.5 apuntando al servidor falso
		assertThat(send(free, "GET", "/api/v1/admin/ai", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, "PUT", "/api/v1/admin/ai", settings("ANTHROPIC", base(), "claude-haiku-5-5", "sk-test-1")))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.hasApiKey").isEqualTo(true);
				assertThat(json).extractingPath("$.providers").asArray().contains("ANTHROPIC", "OPENAI_COMPATIBLE");
			});
		assertThat(body(send(admin, "GET", "/api/v1/admin/ai", null))).doesNotContain("sk-test-1");
		answer = "{\"ok\": true}";
		assertThat(send(admin, "POST", "/api/v1/admin/ai/test", null)).bodyJson().extractingPath("$.answer.ok").isEqualTo(true);
		assertThat(mvc.get().uri("/api/v1/ai/status")).bodyJson()
			.extractingPath("$.features")
			.asArray()
			.containsExactlyInAnyOrder("AUTOCOMPLETE", "NEWS_SUMMARY");

		// Solo Premium
		assertThat(send(free, "POST", "/api/v1/items/ai/suggest", request)).hasStatus(HttpStatus.FORBIDDEN);
		answer = """
				{"attributes": {"platforms": ["PC", "SWITCH", "PLAYSTATION_9"], "genres": ["PLATFORM", "ADVENTURE"],
				  "gameModes": null, "developer": "Team Cherry", "publisher": "Team Cherry", "pegi": "PEGI_99",
				  "rating": 87, "website": "no es una url"},
				 "description": "Aventura de acción en un reino de insectos."}
				""";
		int before = REQUESTS.size();
		MvcTestResult suggested = send(premium, "POST", "/api/v1/items/ai/suggest", request);
		assertThat(suggested).hasStatusOk();
		assertThat(suggested).bodyJson().satisfies(json -> {
			// Valores válidos; los que no cumplen el schema se descartan uno a uno
			assertThat(json).extractingPath("$.attributes.developer").isEqualTo("Team Cherry");
			assertThat(json).extractingPath("$.attributes.genres").asArray().containsExactly("PLATFORM", "ADVENTURE");
			assertThat(json).extractingPath("$.attributes.rating").isEqualTo(87);
			assertThat(json).extractingPath("$.description").isEqualTo("Aventura de acción en un reino de insectos.");
		});
		String suggestion = body(suggested);
		assertThat(suggestion).doesNotContain("PLAYSTATION_9").doesNotContain("PEGI_99").doesNotContain("no es una url");
		String sent = REQUESTS.get(before);
		assertThat(sent).startsWith("anthropic auth=Bearer sk-test-1").contains("\"model\":\"claude-haiku-5-5\"")
			.contains("json_schema").contains("Hollow Knight").contains("\"effort\":\"low\"");

		// Uso registrado con su coste estimado (0,10 $ y 0,50 $ por millón de tokens)
		assertThat(send(admin, "GET", "/api/v1/admin/ai", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.usage[0].feature").isEqualTo("AUTOCOMPLETE");
			assertThat(json).extractingPath("$.usage[0].inputTokens").isEqualTo(1000);
			assertThat(json).extractingPath("$.monthCost").asNumber().satisfies(n -> assertThat(n.doubleValue()).isEqualTo(0.0002));
		});

		// Cambiar de IA es configuración: un proveedor compatible con OpenAI, mismo endpoint
		assertThat(send(admin, "PUT", "/api/v1/admin/ai",
				settings("OPENAI_COMPATIBLE", base() + "/openai", "otro-modelo", null))).hasStatusOk();
		before = REQUESTS.size();
		assertThat(send(premium, "POST", "/api/v1/items/ai/suggest", request)).hasStatusOk();
		assertThat(REQUESTS.get(before)).startsWith("openai auth=Bearer sk-test-1").contains("\"model\":\"otro-modelo\"")
			.contains("\"response_format\"");

		// Límite diario del plan (3 en este usuario): la cuarta petición del día se rechaza
		assertThat(send(premium, "POST", "/api/v1/items/ai/suggest", request)).hasStatusOk();
		assertThat(send(premium, "POST", "/api/v1/items/ai/suggest", request)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);

		// Presupuesto agotado: nada disponible
		assertThat(send(admin, "PUT", "/api/v1/admin/ai",
				settings("OPENAI_COMPATIBLE", base() + "/openai", "otro-modelo", null).replace("\"monthlyBudgetUsd\": 20",
						"\"monthlyBudgetUsd\": 0"))).hasStatusOk();
		assertThat(mvc.get().uri("/api/v1/ai/status")).bodyJson().extractingPath("$.features").asArray().isEmpty();

		// Validación de la configuración
		assertThat(send(admin, "PUT", "/api/v1/admin/ai", settings("OTRO", null, "m", null))).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, "PUT", "/api/v1/admin/ai", settings("OPENAI_COMPATIBLE", null, "m", null)))
			.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void newsSummariesAreGeneratedOncePerLanguage() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn free = auth.registerVerifyAndLogin();
		LoggedIn premium = premium(auth, null);
		send(admin, "PUT", "/api/v1/admin/ai", settings("ANTHROPIC", base(), "claude-haiku-5-5", "sk-test-2"));
		UUID news = news();
		String uri = "/api/v1/news/" + news + "/summary";

		assertThat(send(free, "POST", uri, null)).hasStatus(HttpStatus.FORBIDDEN);
		answer = "{\"points\": [\"Primer punto.\", \"Segundo punto.\"]}";
		int calls = CALLS.get();
		assertThat(send(premium, "POST", uri, null)).bodyJson().extractingPath("$.points").asArray()
			.containsExactly("Primer punto.", "Segundo punto.");
		// Guardado: la segunda vez no se llama al proveedor
		assertThat(send(premium, "POST", uri, null)).bodyJson().extractingPath("$.points").asArray().hasSize(2);
		assertThat(CALLS.get()).isEqualTo(calls + 1);
		// Otro idioma: se genera aparte
		answer = "{\"points\": [\"First point.\"]}";
		assertThat(mvc.post().uri(uri).header(HttpHeaders.AUTHORIZATION, premium.bearer()).header(HttpHeaders.ACCEPT_LANGUAGE, "en"))
			.bodyJson()
			.extractingPath("$.points")
			.asArray()
			.containsExactly("First point.");
		assertThat(CALLS.get()).isEqualTo(calls + 2);
		assertThat(send(premium, "POST", "/api/v1/news/" + UUID.randomUUID() + "/summary", null))
			.hasStatus(HttpStatus.NOT_FOUND);
	}

	private LoggedIn premium(AuthTestSupport auth, Integer dailyLimit) {
		LoggedIn user = auth.registerVerifyAndLogin();
		UUID id = jdbc.sql("SELECT id FROM users WHERE username = :u").param("u", user.username()).query(UUID.class).single();
		Instant until = Instant.now().plus(1, ChronoUnit.DAYS);
		entitlements.grant(id, AiAssistant.FEATURE, true, null, until, "test", null);
		entitlements.grant(id, AiAssistant.DAILY_LIMIT, true, dailyLimit == null ? null : dailyLimit.longValue(), until,
				"test", null);
		return user;
	}

	private UUID news() {
		UUID source = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO news_sources (id, name, url, hobby_id, language) VALUES (:id, 'Fuente IA', :url,
				  '01900000-0000-7000-8000-000000000701', 'en')
				""").param("id", source).param("url", "https://example.com/" + source + ".xml").update();
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO news (id, source_id, external_id, title, summary, url, hobby_id, language, published_at)
				VALUES (:id, :source, :id::text, 'Silksong release date announced', 'Team Cherry confirms the date.', :url,
				  '01900000-0000-7000-8000-000000000701', 'en', now())
				""").param("id", id).param("source", source).param("url", "https://example.com/" + id).update();
		return id;
	}

	private static String settings(String provider, String baseUrl, String model, String apiKey) {
		return """
				{"provider": "%s", "baseUrl": %s, "model": "%s", "apiKey": %s, "priceInputPerMtok": 0.10,
				 "priceOutputPerMtok": 0.50, "monthlyBudgetUsd": 20, "features": ["AUTOCOMPLETE", "NEWS_SUMMARY"]}
				""".formatted(provider, baseUrl == null ? "null" : "\"" + baseUrl + "\"", model,
				apiKey == null ? "null" : "\"" + apiKey + "\"");
	}

	private static String base() {
		return "http://127.0.0.1:" + FAKE.getAddress().getPort();
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request.header(HttpHeaders.AUTHORIZATION, who.bearer()).header(HttpHeaders.ACCEPT_LANGUAGE, "es");
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString();
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static String read(HttpExchange ex) throws IOException {
		return new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
	}

	private static void send(HttpExchange ex, String json) throws IOException {
		byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
		ex.getResponseHeaders().add("Content-Type", "application/json");
		ex.sendResponseHeaders(200, bytes.length);
		try (OutputStream out = ex.getResponseBody()) {
			out.write(bytes);
		}
	}

	private static String quote(String s) {
		return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
	}

	static {
		JsonPath.compile("$");
	}

}
