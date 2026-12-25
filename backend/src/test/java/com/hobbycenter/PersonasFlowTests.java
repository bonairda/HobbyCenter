package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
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

/** Lo que salió de usar la web como varias personas y una tienda (ADR-199 a ADR-202). */
@IntegrationTest
class PersonasFlowTests {

	private static final String LEDGER = "/api/v1/me/ledger";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	AuthTestSupport auth;

	LoggedIn admin;

	@BeforeEach
	void setUp() {
		auth = new AuthTestSupport(mvc, mail);
		admin = auth.admin(jdbc);
	}

	@Test
	void whoLosesTheItemIsTold() {
		LoggedIn seller = auth.registerVerifyAndLogin();
		LoggedIn first = auth.registerVerifyAndLogin();
		LoggedIn second = auth.registerVerifyAndLogin();
		String item = read(send(admin, HttpMethod.POST, "/api/v1/admin/items",
				"{\"hobby\":\"gaming\",\"type\":\"GAME\",\"title\":\"Único %s\"}".formatted(UUID.randomUUID())), "$.id");
		assertThat(send(seller, HttpMethod.PUT, "/api/v1/me/items/" + item, "{\"inCollection\":true}")).hasStatusOk();
		String listing = read(send(seller, HttpMethod.POST, "/api/v1/marketplace/listings",
				"{\"itemId\":\"%s\",\"type\":\"SALE\",\"priceCents\":500}".formatted(item)), "$.id");
		String offers = "/api/v1/marketplace/listings/" + listing + "/offers";
		send(first, HttpMethod.POST, offers, "{\"amountCents\":400}");
		String best = read(send(second, HttpMethod.POST, offers, "{\"amountCents\":500}"), "$.id");
		assertThat(send(seller, HttpMethod.POST, "/api/v1/marketplace/offers/" + best + "/accept", null)).hasStatusOk();

		await(() -> types(first).contains("MARKETPLACE_OFFER_CLOSED"));
		assertThat(types(second)).doesNotContain("MARKETPLACE_OFFER_CLOSED");
	}

	@Test
	void theDayAddsUp() {
		LoggedIn ana = auth.registerVerifyAndLogin();
		String today = LocalDate.now(java.time.ZoneOffset.UTC).toString();
		send(ana, HttpMethod.POST, LEDGER + "/lots", "{\"title\":\"Caja\",\"quantity\":2,\"buyCents\":3000}");
		send(ana, HttpMethod.POST, LEDGER + "/lots",
				"{\"title\":\"Carta\",\"buyCents\":1000,\"boughtOn\":\"2024-01-02\",\"sellCents\":1800,\"costsCents\":100}");

		assertThat(send(ana, HttpMethod.GET, LEDGER + "/report", null)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.from").isEqualTo(today);
			assertThat(json).extractingPath("$.boughtCents").isEqualTo(3000);
			assertThat(json).extractingPath("$.boughtUnits").isEqualTo(2);
			assertThat(json).extractingPath("$.soldCents").isEqualTo(1800);
			assertThat(json).extractingPath("$.profitCents").isEqualTo(700);
			assertThat(json).extractingPath("$.balanceCents").isEqualTo(-1300);
			assertThat(json).extractingPath("$.moves[*].kind").asArray().containsExactlyInAnyOrder("BUY", "SELL");
		});
		// La compra de la carta es de otro día: solo sale al pedirlo
		assertThat(send(ana, HttpMethod.GET, LEDGER + "/report?from=2024-01-01&to=2024-01-31", null)).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.moves").asArray().hasSize(1);
				assertThat(json).extractingPath("$.boughtCents").isEqualTo(1000);
			});
		assertThat(send(ana, HttpMethod.GET, LEDGER + "/report?from=2024-02-01&to=2024-01-01", null))
			.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void aPublicDashboardCanBeCopiedButNotItsNotes() {
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String name = "Mesa " + UUID.randomUUID();
		String id = read(send(ana, HttpMethod.POST, "/api/v1/me/dashboards", "{\"name\":\"%s\"}".formatted(name)), "$.id");
		String body = """
				{"name":"%s","visibility":"%s","widgets":[
				  {"widget":"NOTE","w":4,"h":2,"config":{"text":"cosa mía"}},{"widget":"NOW_PLAYING","w":8,"h":2,"config":{}}]}""";
		String copy = "{\"name\":\"El mío\",\"copyOf\":\"%s\"}".formatted(id);

		assertThat(send(ana, HttpMethod.PUT, "/api/v1/me/dashboards/" + id, body.formatted(name, "PRIVATE"))).hasStatusOk();
		assertThat(shared(bob)).doesNotContain(name);
		assertThat(send(bob, HttpMethod.POST, "/api/v1/me/dashboards", copy)).hasStatus(HttpStatus.NOT_FOUND);

		assertThat(send(ana, HttpMethod.PUT, "/api/v1/me/dashboards/" + id, body.formatted(name, "PUBLIC"))).hasStatusOk();
		assertThat(shared(bob)).contains(name);
		assertThat(shared(ana)).doesNotContain(name);
		MvcTestResult mine = send(bob, HttpMethod.POST, "/api/v1/me/dashboards", copy);
		assertThat(mine).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.visibility").isEqualTo("PRIVATE");
			assertThat(json).extractingPath("$.widgets[*].widget").asArray().containsExactly("NOTE", "NOW_PLAYING");
		});
		assertThat(text(mine)).doesNotContain("cosa mía");
	}

	@Test
	void eachPersonArrangesTheirScreens() {
		LoggedIn ana = auth.registerVerifyAndLogin();
		String look = """
				{"appearance":{"cardSize":"LARGE","width":"CENTERED","hiddenBlocks":["NEWS"],
				 "hobbyTabs":{"gaming":["/h/gaming/lists","https://fuera.example"]}}}""";
		assertThat(send(ana, HttpMethod.PUT, "/api/v1/me/preferences", look)).hasStatusOk().bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.appearance.cardSize").isEqualTo("LARGE");
			assertThat(json).extractingPath("$.appearance.width").isEqualTo("CENTERED");
			assertThat(json).extractingPath("$.appearance.hiddenBlocks").asArray().containsExactly("NEWS");
			assertThat(json).extractingPath("$.appearance.hobbyTabs.gaming").asArray().containsExactly("/h/gaming/lists");
			assertThat(json).extractingPath("$.appearance.accent").isEqualTo("AZURE");
		});
		assertThat(send(ana, HttpMethod.PUT, "/api/v1/me/preferences", "{\"appearance\":{\"cardSize\":\"HUGE\"}}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void adminChangesAreAuditedAndResponsesTimed() {
		String item = read(send(admin, HttpMethod.POST, "/api/v1/admin/items",
				"{\"hobby\":\"gaming\",\"type\":\"GAME\",\"title\":\"Auditado %s\"}".formatted(UUID.randomUUID())), "$.id");
		assertThat(send(admin, HttpMethod.POST, "/api/v1/admin/items/" + item + "/archive", "{}").getResponse().getStatus())
			.isLessThan(500);
		assertThat(jdbc.sql("""
				SELECT count(*) FROM audit_logs WHERE action = 'admin.request' AND details ->> 'path' = '/api/v1/admin/items'
				AND ip IS NOT NULL AND actor_id IS NOT NULL""").query(Long.class).single()).isPositive();

		assertThat(send(admin, HttpMethod.GET, "/api/v1/admin/performance", null)).hasStatusOk();
		LoggedIn ana = auth.registerVerifyAndLogin();
		assertThat(send(ana, HttpMethod.GET, "/api/v1/admin/performance", null)).hasStatus(HttpStatus.FORBIDDEN);
	}

	private String shared(LoggedIn who) {
		return text(send(who, HttpMethod.GET, "/api/v1/shared-dashboards", null));
	}

	private List<String> types(LoggedIn who) {
		return JsonPath.read(text(send(who, HttpMethod.GET, "/api/v1/me/notifications", null)), "$.content[*].type");
	}

	private static void await(Supplier<Boolean> done) {
		Instant end = Instant.now().plus(Duration.ofSeconds(10));
		while (!done.get()) {
			assertThat(Instant.now()).isBefore(end);
			try {
				Thread.sleep(100);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				return;
			}
		}
	}

	private static String read(MvcTestResult result, String path) {
		return JsonPath.read(text(result), path);
	}

	private static String text(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		}
		catch (java.io.UnsupportedEncodingException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private MvcTestResult send(LoggedIn who, HttpMethod method, String uri, String body) {
		var request = mvc.method(method).uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (body != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return request.exchange();
	}

}
