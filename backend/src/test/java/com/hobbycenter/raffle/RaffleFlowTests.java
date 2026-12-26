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

	@Test
	void verifiedShopsRunTheirOwnRaffles() {
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn ana = auth.registerVerifyAndLogin();
		String shop = content(send(owner, HttpMethod.POST, "/api/v1/shops",
				"{\"name\":\"Tienda " + UUID.randomUUID().toString().substring(0, 8) + "\"}"));
		String mine = MINE + "/hosted?shop=" + JsonPath.<String>read(shop, "$.slug");
		UUID shopId = UUID.fromString(JsonPath.read(shop, "$.id"));
		String ready = "\"published\":true,\"prizes\":2,\"popup\":true,\"terms\":{\"es\":\"Una por persona\"},"
				+ "\"segments\":[{\"key\":\"LANGUAGE\",\"param\":\"en\"}]";

		// Sin verificar no puede; quien no es del equipo, ni sabe que existe
		assertThat(send(owner, HttpMethod.GET, mine, null)).bodyJson().extractingPath("$.blocked").isEqualTo("NOT_VERIFIED");
		assertThat(send(owner, HttpMethod.POST, mine, body(tag, ready))).hasStatus(HttpStatus.FORBIDDEN);
		jdbc.sql("UPDATE shops SET verified = true WHERE id = :s").param("s", shopId).update();
		assertThat(send(ana, HttpMethod.POST, mine, body(tag, ready))).hasStatus(HttpStatus.NOT_FOUND);

		// Sin bases no se publica
		assertThat(send(owner, HttpMethod.POST, mine, body(tag, "\"published\":true"))).hasStatus(HttpStatus.BAD_REQUEST);
		MvcTestResult created = send(owner, HttpMethod.POST, mine, body(tag, ready));
		assertThat(created).hasStatus(HttpStatus.CREATED);
		// La ventana y a quién va no los decide la tienda
		assertThat(created).bodyJson().extractingPath("$.popup").isEqualTo(false);
		assertThat(created).bodyJson().extractingPath("$.segments").asArray().isEmpty();
		assertThat(created).bodyJson().extractingPath("$.autoDraw").isEqualTo(true);
		String id = JsonPath.read(content(created), "$.id");

		// Lo ve cualquiera, con quién lo organiza; el equipo de la tienda no participa
		String seen = content(send(ana, HttpMethod.GET, MINE, null));
		assertThat(JsonPath.<java.util.List<String>>read(seen, "$[?(@.id == '" + id + "')].host.name"))
			.containsExactly(JsonPath.<String>read(shop, "$.name"));
		assertThat(send(owner, HttpMethod.PUT, MINE + "/" + id + "/entry", null)).hasStatus(HttpStatus.CONFLICT);
		assertThat(send(ana, HttpMethod.PUT, MINE + "/" + id + "/entry", null)).hasStatusOk();

		// Con gente apuntada no se quitan premios ni se cambian las bases
		String update = MINE + "/hosted/" + id;
		assertThat(send(owner, HttpMethod.PUT, update, body(tag, ready.replace(":2", ":1")))).hasStatus(HttpStatus.CONFLICT);
		assertThat(send(owner, HttpMethod.PUT, update, body(tag, ready.replace("Una", "Dos")))).hasStatus(HttpStatus.CONFLICT);
		assertThat(send(owner, HttpMethod.PUT, update, body(tag, ready.replace(":2", ":3")))).hasStatusOk();
		assertThat(send(ana, HttpMethod.PUT, update, body(tag, ready))).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, HttpMethod.DELETE, update, null)).hasStatus(HttpStatus.NOT_FOUND);

		// Una tienda suspendida no sortea; la administración ve de quién es y lo sortea al volver
		jdbc.sql("UPDATE shops SET status = 'SUSPENDED' WHERE id = :s").param("s", shopId).update();
		assertThat(send(auth.registerVerifyAndLogin(), HttpMethod.PUT, MINE + "/" + id + "/entry", null))
			.hasStatus(HttpStatus.NOT_FOUND);
		jdbc.sql("UPDATE shops SET status = 'ACTIVE' WHERE id = :s").param("s", shopId).update();
		jdbc.sql("UPDATE raffles SET starts_at = now() - interval '2 days', ends_at = now() - interval '1 minute' WHERE id = :id")
			.param("id", UUID.fromString(id))
			.update();
		assertThat(send(admin, HttpMethod.POST, ADMIN + "/" + id + "/draw", null)).bodyJson()
			.extractingPath("$.winners.length()")
			.isEqualTo(1);
		assertThat(send(owner, HttpMethod.DELETE, update, null)).hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void peopleRunRafflesOnlyWhenAllowed() {
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String mine = MINE + "/hosted";
		String ready = "\"published\":true,\"terms\":{\"es\":\"Una por persona\"}";
		assertThat(send(ana, HttpMethod.GET, mine, null)).bodyJson().extractingPath("$.blocked").isEqualTo("NOT_ENABLED");
		assertThat(send(ana, HttpMethod.POST, mine, body(tag, ready))).hasStatus(HttpStatus.FORBIDDEN);

		// La administración se lo permite en su ficha
		String grants = "/api/v1/admin/users/" + id(ana) + "/entitlements";
		assertThat(send(admin, HttpMethod.POST, grants, "{\"featureKey\":\"raffles.create\",\"enabled\":true}"))
			.hasStatus2xxSuccessful();
		String raffle = JsonPath.read(content(send(ana, HttpMethod.POST, mine, body(tag, ready))), "$.id");
		assertThat(send(bob, HttpMethod.PUT, MINE + "/" + raffle + "/entry", null)).hasStatusOk();
		assertThat(send(bob, HttpMethod.DELETE, mine + "/" + raffle, null)).hasStatus(HttpStatus.NOT_FOUND);
		for (int i = 0; i < 2; i++) {
			assertThat(send(ana, HttpMethod.POST, mine, body(tag, ready))).hasStatus(HttpStatus.CREATED);
		}
		assertThat(send(ana, HttpMethod.POST, mine, body(tag, ready))).hasStatus(HttpStatus.CONFLICT);

		// Y se lo quita: los que hay siguen, pero no hace más
		send(admin, HttpMethod.POST, grants, "{\"featureKey\":\"raffles.create\",\"enabled\":false}");
		assertThat(send(ana, HttpMethod.PUT, mine + "/" + raffle, body(tag, ready))).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(ana, HttpMethod.DELETE, mine + "/" + raffle, null)).hasStatus(HttpStatus.NO_CONTENT);
	}

	@Test
	void joinOnlyPremiumOrThePeopleChosen() {
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String anaName = JsonPath.read(content(send(ana, HttpMethod.GET, "/api/v1/me", null)), "$.username");
		String notices = "/api/v1/me/notifications?size=20";

		// Personas elegidas: solo ellas lo ven, y reciben un aviso
		String chosen = "\"published\":true,\"access\":\"SELECTED\",\"people\":[%s]";
		assertThat(send(admin, HttpMethod.POST, ADMIN, body(tag, chosen.formatted("")))).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, HttpMethod.POST, ADMIN, body(tag, chosen.formatted("\"nadie_asi\""))))
			.hasStatus(HttpStatus.BAD_REQUEST);
		String made = content(send(admin, HttpMethod.POST, ADMIN, body(tag, chosen.formatted("\"" + anaName + "\""))));
		String id = JsonPath.read(made, "$.id");
		assertThat(JsonPath.<String>read(made, "$.people[0].username")).isEqualTo(anaName);
		assertThat(content(send(ana, HttpMethod.GET, MINE, null))).contains(id);
		assertThat(content(send(bob, HttpMethod.GET, MINE, null))).doesNotContain(id);
		assertThat(content(send(bob, HttpMethod.GET, MINE + "/popup", null))).doesNotContain(id);
		assertThat(send(bob, HttpMethod.PUT, MINE + "/" + id + "/entry", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(ana, HttpMethod.PUT, MINE + "/" + id + "/entry", null)).hasStatusOk();
		org.awaitility.Awaitility.await()
			.atMost(java.time.Duration.ofSeconds(10))
			.untilAsserted(() -> assertThat(content(send(ana, HttpMethod.GET, notices, null))).contains("RAFFLE_INVITED"));

		// Guardarlo otra vez no vuelve a avisar
		send(admin, HttpMethod.PUT, ADMIN + "/" + id, body(tag, chosen.formatted("\"" + anaName + "\"")));
		assertThat(jdbc.sql("SELECT count(*) FROM raffle_invites WHERE raffle_id = :id AND notified_at IS NOT NULL")
			.param("id", UUID.fromString(id))
			.query(Long.class)
			.single()).isEqualTo(1);

		// Solo Premium
		send(admin, HttpMethod.PUT, ADMIN + "/" + id, body(tag, "\"published\":true,\"access\":\"PREMIUM\""));
		assertThat(send(bob, HttpMethod.PUT, MINE + "/" + id + "/entry", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(admin, HttpMethod.PUT, "/api/v1/admin/users/" + id(bob) + "/subscription",
				"{\"plan\":\"PREMIUM\",\"endsAt\":\"" + Instant.now().plus(30, ChronoUnit.DAYS) + "\"}"))
			.hasStatus2xxSuccessful();
		assertThat(send(bob, HttpMethod.PUT, MINE + "/" + id + "/entry", null)).bodyJson()
			.extractingPath("$.access")
			.isEqualTo("PREMIUM");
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
