package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.shared.mail.EmailSender.EmailMessage;
import com.jayway.jsonpath.JsonPath;

/** Resumen por email con lo que sigues, tiendas seguidas y avisos agrupados (ADR-083). */
@IntegrationTest
class DigestTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ApplicationContext context;

	@Test
	void digestBringsNewsFromCommunitiesPeopleAndShops() throws Exception {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		LoggedIn carla = auth.registerVerifyAndLogin();
		UUID item = item("Juego del resumen " + UUID.randomUUID());

		// Ana activa el resumen semanal agrupando los avisos
		assertThat(send(ana, "PUT", "/api/v1/me/notification-settings", "{\"digest\":\"WEEKLY\",\"groupEmails\":true}"))
			.bodyJson()
			.extractingPath("$.groupEmails")
			.isEqualTo(true);
		assertThat(send(ana, "GET", "/api/v1/me/notification-settings", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.digest").isEqualTo("WEEKLY");
			assertThat(json).extractingPath("$.groupEmails").isEqualTo(true);
		});
		jdbc.sql("UPDATE notification_settings SET last_digest_at = now() - interval '8 days' WHERE user_id = :u")
			.param("u", userId(ana))
			.update();

		// Comunidad: Bob la crea, Ana entra y Bob abre un tema
		String slug = JsonPath.read(body(send(bob, "POST", "/api/v1/communities",
				"{\"name\":\"Club resumen %s\",\"visibility\":\"PUBLIC\"}".formatted(UUID.randomUUID().toString().substring(0, 6)))),
				"$.slug");
		String forum = JsonPath.read(body(send(bob, "GET", "/api/v1/communities/" + slug, null)), "$.forums[0].id");
		assertThat(send(ana, "POST", "/api/v1/communities/" + slug + "/membership", null)).hasStatusOk();
		send(bob, "POST", "/api/v1/forums/" + forum + "/topics", "{\"title\":\"Quedada del sábado\",\"body\":\"¿Quién viene?\"}");

		// Persona: Ana sigue a Bob, que añade algo a su colección
		assertThat(send(ana, "PUT", "/api/v1/me/following/" + bob.username(), null)).hasStatus(HttpStatus.NO_CONTENT);
		send(bob, "PUT", "/api/v1/me/items/" + item, "{\"inCollection\":true}");
		await(() -> jdbc.sql("SELECT count(*) FROM activities WHERE actor_id = :u")
			.param("u", userId(bob))
			.query(Long.class)
			.single() > 0);

		// Tienda: Carla la abre, Ana la sigue y Carla publica un producto
		String shop = JsonPath.read(body(send(carla, "POST", "/api/v1/shops", "{\"name\":\"Tienda resumen\"}")), "$.id");
		assertThat(send(null, "GET", "/api/v1/shops/" + shop + "/follow", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.following").isEqualTo(false);
			assertThat(json).extractingPath("$.followers").isEqualTo(0);
		});
		assertThat(send(ana, "PUT", "/api/v1/shops/" + shop + "/follow", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.following").isEqualTo(true);
			assertThat(json).extractingPath("$.followers").isEqualTo(1);
		});
		assertThat(send(carla, "POST", "/api/v1/shops/" + shop + "/products",
				"{\"itemId\":\"%s\",\"priceCents\":1500,\"stock\":2}".formatted(item))).hasStatus(HttpStatus.CREATED);

		// Vista previa: las tres secciones
		assertThat(send(ana, "GET", "/api/v1/me/digest/preview", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.sections[*].key").asArray().containsExactly("COMMUNITIES", "PEOPLE", "SHOPS");
			assertThat(json).extractingPath("$.sections[0].entries[0].title").isEqualTo("Quedada del sábado");
			assertThat(json).extractingPath("$.sections[0].entries[0].path").asString().startsWith("/c/" + slug + "/t/");
			assertThat(json).extractingPath("$.sections[1].entries[0].path").isEqualTo("/u/" + bob.username());
			assertThat(json).extractingPath("$.sections[2].entries[0].path").asString().startsWith("/s/");
		});

		// Avisos agrupados: la solicitud de amistad (que va por email) no llega en un correo suelto
		assertThat(send(carla, "POST", "/api/v1/me/friends/requests", "{\"username\":\"%s\"}".formatted(ana.username())))
			.hasStatus(HttpStatus.CREATED);
		await(() -> jdbc.sql("SELECT count(*) FROM notification_deliveries WHERE recipient_id = :u AND channel = 'EMAIL'")
			.param("u", userId(ana))
			.query(Long.class)
			.single() > 0);
		invoke("deliveryDispatcher", "dispatchPending");
		assertThat(jdbc.sql("SELECT DISTINCT last_error FROM notification_deliveries WHERE recipient_id = :u AND channel = 'EMAIL'")
			.param("u", userId(ana))
			.query(String.class)
			.list()).containsOnly("Grouped in digest");

		// El resumen trae el aviso y las novedades
		mail.sent().clear();
		invoke("digestJob", "sendDue");
		EmailMessage digest = mail.sent().stream().filter(m -> m.to().equals(ana.email())).findFirst().orElseThrow();
		assertThat(digest.htmlBody()).contains("Temas nuevos en tus comunidades")
			.contains("Quedada del sábado")
			.contains("Personas que sigues")
			.contains("Tiendas que sigues")
			.contains("1 producto nuevo")
			.contains("/c/" + slug + "/t/");
		assertThat(digest.textBody()).contains("Quedada del sábado");

		// Dejar de seguir la tienda
		assertThat(send(ana, "DELETE", "/api/v1/shops/" + shop + "/follow", null)).bodyJson()
			.extractingPath("$.followers")
			.isEqualTo(0);
	}

	@Test
	void withoutGroupingTheDigestStillSendsJustNews() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		// Sin resumen activo, agrupar no tiene efecto (y la vista previa cuenta una semana)
		assertThat(send(ana, "PUT", "/api/v1/me/notification-settings", "{\"digest\":\"NONE\",\"groupEmails\":true}"))
			.hasStatusOk();
		assertThat(send(ana, "GET", "/api/v1/me/digest/preview", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.digest").isEqualTo("NONE");
			assertThat(json).extractingPath("$.sections").asArray().isEmpty();
		});
		String slug = JsonPath.read(body(send(bob, "POST", "/api/v1/communities",
				"{\"name\":\"Club diario %s\",\"visibility\":\"PUBLIC\"}".formatted(UUID.randomUUID().toString().substring(0, 6)))),
				"$.slug");
		String forum = JsonPath.read(body(send(bob, "GET", "/api/v1/communities/" + slug, null)), "$.forums[0].id");
		send(ana, "POST", "/api/v1/communities/" + slug + "/membership", null);
		send(bob, "POST", "/api/v1/forums/" + forum + "/topics", "{\"title\":\"Novedad diaria\",\"body\":\"Hola\"}");
		// Resumen diario sin avisos sin leer: solo novedades, con su propio asunto
		send(ana, "PUT", "/api/v1/me/notification-settings", "{\"digest\":\"DAILY\"}");
		jdbc.sql("UPDATE notification_settings SET last_digest_at = now() - interval '2 days' WHERE user_id = :u")
			.param("u", userId(ana))
			.update();
		jdbc.sql("UPDATE notifications SET read_at = now() WHERE recipient_id = :u").param("u", userId(ana)).update();
		mail.sent().clear();
		invoke("digestJob", "sendDue");
		EmailMessage digest = mail.sent().stream().filter(m -> m.to().equals(ana.email())).findFirst().orElseThrow();
		assertThat(digest.subject()).isEqualTo("Tu resumen de HobbyCenter");
		assertThat(digest.htmlBody()).contains("Novedad diaria");
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "dg-" + id).update();
		return id;
	}

	private UUID userId(LoggedIn who) {
		return jdbc.sql("SELECT id FROM users WHERE username = :u").param("u", who.username()).query(UUID.class).single();
	}

	private void invoke(String bean, String method) {
		Object target = context.getBean(bean);
		try {
			var m = target.getClass().getMethod(method);
			m.setAccessible(true);
			m.invoke(target);
		}
		catch (ReflectiveOperationException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private static void await(BooleanSupplier condition) throws InterruptedException {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
		while (!condition.getAsBoolean()) {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Condition not met in time");
			}
			Thread.sleep(100);
		}
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request.header(HttpHeaders.ACCEPT_LANGUAGE, "es");
		if (who != null) {
			request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		}
		if (json != null) {
			request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

	private static String body(MvcTestResult result) {
		try {
			return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

}
