package com.hobbycenter.community;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/**
 * Fase 10 (cierre de deuda): avatar, orden de foros, mover topics, búsqueda, marcas de
 * leído, widget «Mis comunidades» y borrado del contenido desde un reporte.
 */
@IntegrationTest
class CommunityExtrasTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void avatarForumsSearchReadsWidgetAndReportRemoval() throws IOException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn admin = auth.admin(jdbc);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();

		String created = body(send(ana, "POST", "/api/v1/communities",
				"{\"name\":\"Pixel Art " + ana.username() + "\",\"visibility\":\"PUBLIC\"}"));
		String slug = JsonPath.read(created, "$.slug");
		String general = JsonPath.read(created, "$.forums[0].id");

		// Avatar: solo una imagen AVATAR subida por quien edita
		String avatar = JsonPath.read(body(mvc.post()
			.uri("/api/v1/files?purpose=AVATAR")
			.multipart()
			.file(new MockMultipartFile("file", "logo.png", "image/png", png()))
			.header(HttpHeaders.AUTHORIZATION, ana.bearer())
			.exchange()), "$.id");
		assertThat(send(bob, "POST", "/api/v1/communities/" + slug + "/membership", null)).hasStatusOk();
		assertThat(send(ana, "PATCH", "/api/v1/communities/" + slug, "{\"avatarFileId\":\"" + java.util.UUID.randomUUID() + "\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "PATCH", "/api/v1/communities/" + slug, "{\"avatarFileId\":\"" + avatar + "\"}")).bodyJson()
			.extractingPath("$.avatarUrl")
			.isEqualTo("/api/v1/files/" + avatar);
		assertThat(send(null, "GET", "/api/v1/communities?q=pixel", null)).bodyJson()
			.extractingPath("$.content[0].avatarUrl")
			.isEqualTo("/api/v1/files/" + avatar + "?size=thumb");

		// Cabecera: imagen BANNER propia (una AVATAR no vale); se puede quitar sin tocar el avatar
		String banner = JsonPath.read(body(mvc.post()
			.uri("/api/v1/files?purpose=BANNER")
			.multipart()
			.file(new MockMultipartFile("file", "banner.png", "image/png", png()))
			.header(HttpHeaders.AUTHORIZATION, ana.bearer())
			.exchange()), "$.id");
		assertThat(send(ana, "PATCH", "/api/v1/communities/" + slug, "{\"bannerFileId\":\"" + avatar + "\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(ana, "PATCH", "/api/v1/communities/" + slug, "{\"bannerFileId\":\"" + banner + "\"}")).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.bannerUrl").isEqualTo("/api/v1/files/" + banner);
				assertThat(json).extractingPath("$.avatarUrl").isEqualTo("/api/v1/files/" + avatar);
			});
		assertThat(send(ana, "PATCH", "/api/v1/communities/" + slug, "{\"removeBanner\":true}")).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.bannerUrl").isNull();
				assertThat(json).extractingPath("$.avatarUrl").isEqualTo("/api/v1/files/" + avatar);
			});

		// Orden de foros: solo quien modera y con todos los foros
		String news = JsonPath.read(body(send(ana, "POST", "/api/v1/communities/" + slug + "/forums", "{\"name\":\"Novedades\"}")),
				"$.id");
		assertThat(send(ana, "PUT", "/api/v1/communities/" + slug + "/forums/order", "{\"forumIds\":[\"" + news + "\"]}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(bob, "PUT", "/api/v1/communities/" + slug + "/forums/order",
				"{\"forumIds\":[\"" + news + "\",\"" + general + "\"]}"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(ana, "PUT", "/api/v1/communities/" + slug + "/forums/order",
				"{\"forumIds\":[\"" + news + "\",\"" + general + "\"]}"))
			.bodyJson()
			.extractingPath("$[*].name")
			.asArray()
			.containsExactly("Novedades", "General");

		// Marcas de leído: el topic de bob está sin leer para ana hasta que lo abre
		String topic = JsonPath.read(body(send(bob, "POST", "/api/v1/forums/" + general + "/topics",
				"{\"title\":\"Paletas de 16 colores\",\"body\":\"¿Qué paleta usáis para sprites?\"}")), "$.id");
		assertThat(send(bob, "GET", "/api/v1/forums/" + general + "/topics", null)).bodyJson()
			.extractingPath("$.topics[0].unread")
			.isEqualTo(false);
		assertThat(unread(ana, general)).isTrue();
		send(ana, "GET", "/api/v1/topics/" + topic, null);
		assertThat(unread(ana, general)).isFalse();
		String reply = JsonPath.read(body(send(bob, "POST", "/api/v1/topics/" + topic + "/posts",
				"{\"body\":\"Yo uso la de PICO-8, muy recomendable\"}")), "$.id");
		assertThat(unread(ana, general)).isTrue();
		assertThat(send(ana, "GET", "/api/v1/topics/" + topic, null)).bodyJson()
			.extractingPath("$.firstUnreadPostId")
			.isEqualTo(reply);
		assertThat(unread(ana, general)).isFalse();
		assertThat(send(null, "GET", "/api/v1/forums/" + general + "/topics", null)).bodyJson()
			.extractingPath("$.topics[0].unread")
			.isEqualTo(false);

		// Temas recientes y cifras en la lista de comunidades (ADR-176)
		assertThat(send(null, "GET", "/api/v1/topics/recent?limit=20", null)).bodyJson()
			.extractingPath("$[?(@.id=='" + topic + "')].communitySlug")
			.isEqualTo(List.of(slug));
		assertThat(send(null, "GET", "/api/v1/topics/recent?community=" + slug, null)).bodyJson()
			.extractingPath("$[*].id").asArray().containsExactly(topic);
		assertThat(send(null, "GET", "/api/v1/communities?q=pixel", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.content[0].topicCount").isEqualTo(1);
			assertThat(json).extractingPath("$.content[0].lastPostAt").isNotNull();
		});
		// En una privada, ni sus temas ni sus cifras salen fuera
		String hidden = body(send(ana, "POST", "/api/v1/communities",
				"{\"name\":\"Secreta " + ana.username() + "\",\"visibility\":\"PRIVATE\"}"));
		String secret = JsonPath.read(body(send(ana, "POST",
				"/api/v1/forums/" + JsonPath.<String>read(hidden, "$.forums[0].id") + "/topics",
				"{\"title\":\"Plan secreto\",\"body\":\"Nadie más lo lee\"}")), "$.id");
		assertThat(send(ana, "GET", "/api/v1/topics/recent?limit=20", null)).bodyJson()
			.extractingPath("$[*].id").asArray().contains(secret);
		assertThat(send(bob, "GET", "/api/v1/topics/recent?limit=20", null)).bodyJson()
			.extractingPath("$[*].id").asArray().doesNotContain(secret);
		assertThat(send(bob, "GET", "/api/v1/communities?q=secreta", null)).bodyJson()
			.extractingPath("$.content[0].topicCount")
			.isEqualTo(0);

		// Búsqueda: por texto de un post y por título (post inicial)
		assertThat(send(null, "GET", "/api/v1/communities/" + slug + "/search?q=pico-8", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].postId").isEqualTo(reply);
			assertThat(json).extractingPath("$[0].topicTitle").isEqualTo("Paletas de 16 colores");
			assertThat(json).extractingPath("$[0].forumName").isEqualTo("General");
		});
		assertThat(send(null, "GET", "/api/v1/communities/" + slug + "/search?q=colores", null)).bodyJson()
			.extractingPath("$[0].excerpt")
			.isEqualTo("¿Qué paleta usáis para sprites?");
		assertThat(send(null, "GET", "/api/v1/communities/" + slug + "/search?q=x", null)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(JsonPath.<List<Object>>read(body(send(null, "GET", "/api/v1/communities/" + slug + "/search?q=zzz", null)),
				"$")).isEmpty();

		// Mover el topic a otro foro (moderación, misma comunidad)
		assertThat(send(bob, "PATCH", "/api/v1/topics/" + topic, "{\"forumId\":\"" + news + "\"}"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(ana, "PATCH", "/api/v1/topics/" + topic, "{\"forumId\":\"" + news + "\"}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(null, "GET", "/api/v1/topics/" + topic, null)).bodyJson()
			.extractingPath("$.forum.name")
			.isEqualTo("Novedades");

		// Widget «Mis comunidades»; en una privada, solo para su dueño
		String privateSlug = JsonPath.read(body(send(bob, "POST", "/api/v1/communities",
				"{\"name\":\"Taller privado " + bob.username() + "\",\"visibility\":\"PRIVATE\"}")), "$.slug");
		assertThat(send(bob, "POST", "/api/v1/me/widgets/preview", "{\"widget\":\"MY_COMMUNITIES\",\"config\":{\"limit\":5}}"))
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.state").isEqualTo("OK");
				assertThat(json).extractingPath("$.communities[*].slug").asArray().containsExactly(slug, privateSlug);
				assertThat(json).extractingPath("$.communities[0].role").isEqualTo("MEMBER");
			});

		// Resolver el reporte borrando el post
		String report = JsonPath.read(body(send(ana, "POST", "/api/v1/reports",
				"{\"targetType\":\"POST\",\"targetId\":\"%s\",\"reason\":\"SPAM\"}".formatted(reply))), "$.id");
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + report + "/dismiss", "{\"removeContent\":true}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(admin, "POST", "/api/v1/admin/reports/" + report + "/resolve", "{\"removeContent\":true}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(null, "GET", "/api/v1/topics/" + topic, null)).bodyJson()
			.extractingPath("$.posts[1].deleted")
			.isEqualTo(true);
		assertThat(jdbc.sql("SELECT action FROM moderation_actions WHERE report_id = :r ORDER BY action")
			.param("r", java.util.UUID.fromString(report))
			.query(String.class)
			.list()).containsExactly("HIDE", "RESOLVE");
	}

	private boolean unread(LoggedIn who, String forum) {
		return JsonPath.read(body(send(who, "GET", "/api/v1/forums/" + forum + "/topics", null)), "$.topics[0].unread");
	}

	private static byte[] png() throws IOException {
		BufferedImage image = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return out.toByteArray();
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "PATCH" -> mvc.patch().uri(uri);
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
