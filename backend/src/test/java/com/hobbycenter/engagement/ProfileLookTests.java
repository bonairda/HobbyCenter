package com.hobbycenter.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;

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

/** Foto, banner y marcos que dan los logros (ADR-314). */
@IntegrationTest
class ProfileLookTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void imagesAndFrames() throws IOException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		String avatar = upload(ana, "AVATAR");
		String banner = upload(ana, "BANNER");

		// Cada imagen, para lo suyo y de quien la subió
		assertThat(look(ana, banner, null, null)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(look(bob, avatar, null, null)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(look(ana, UUID.randomUUID().toString(), null, null)).hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(look(ana, avatar, banner, null)).hasStatusOk();

		// El marco, solo con su logro; uno que no existe, tampoco
		assertThat(look(ana, avatar, banner, "GOLD")).hasStatus(HttpStatus.CONFLICT);
		assertThat(look(ana, avatar, banner, "NOPE")).hasStatus(HttpStatus.CONFLICT);
		UUID id = jdbc.sql("SELECT id FROM users WHERE username = :u").param("u", ana.username()).query(UUID.class).single();
		jdbc.sql("""
				INSERT INTO user_achievements (user_id, achievement_id, unlocked_at)
				SELECT :u, id, now() FROM achievements WHERE frame = 'GOLD'
				""").param("u", id).update();
		assertThat(look(ana, avatar, banner, "GOLD")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.avatarFrame")
			.isEqualTo("GOLD");

		// Lo ve cualquiera, y sale en los logros qué marco da cada uno
		assertThat(send(bob, "GET", "/api/v1/users/" + ana.username(), null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.avatarFrame").isEqualTo("GOLD");
			assertThat(json).extractingPath("$.avatarUrl").isEqualTo("/api/v1/files/" + avatar + "?size=thumb");
			assertThat(json).extractingPath("$.bannerUrl").isEqualTo("/api/v1/files/" + banner);
		});
		assertThat(send(ana, "GET", "/api/v1/users/" + ana.username() + "/achievements", null)).bodyJson()
			.extractingPath("$.achievements[*].frame")
			.asArray()
			.contains("GOLD");

		// Quitarlo todo
		assertThat(look(ana, null, null, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.avatarUrl").isNull();
			assertThat(json).extractingPath("$.bannerUrl").isNull();
			assertThat(json).extractingPath("$.avatarFrame").isNull();
		});
	}

	private MvcTestResult look(LoggedIn who, String avatar, String banner, String frame) {
		return send(who, "PUT", "/api/v1/me/profile/look", "{\"avatarFileId\":" + quoted(avatar) + ",\"bannerFileId\":"
				+ quoted(banner) + ",\"avatarFrame\":" + quoted(frame) + "}");
	}

	private static String quoted(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	private String upload(LoggedIn who, String purpose) throws IOException {
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", png);
		MvcTestResult result = mvc.post()
			.uri("/api/v1/files?purpose=" + purpose)
			.multipart()
			.file(new MockMultipartFile("file", "foto.png", "image/png", png.toByteArray()))
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.exchange();
		return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String body) {
		var request = mvc.method(org.springframework.http.HttpMethod.valueOf(method))
			.uri(uri)
			.header(HttpHeaders.AUTHORIZATION, who.bearer());
		return (body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body)).exchange();
	}

}
