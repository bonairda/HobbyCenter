package com.hobbycenter.content.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;

import javax.imageio.ImageIO;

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
import com.hobbycenter.content.internal.CardPictureTests.CardPictureFixtures;
import com.hobbycenter.files.FileCatalog.FilePurpose;
import com.hobbycenter.files.ImageStore;
import com.jayway.jsonpath.JsonPath;

/** Reconocer una carta por su dibujo (ADR-159): huellas de las portadas y búsqueda con la de la foto. */
@IntegrationTest
class CardPictureScanTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ImageStore images;

	@Autowired
	CardPictureIndex index;

	@Autowired
	CardPictureMatcher matcher;

	@Test
	void theArtworkFindsTheCardAndTheFooterPicksTheReprint() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		jdbc.sql("UPDATE hobbies SET status = 'ACTIVE' WHERE slug = 'tcg'").update();
		UUID hobby = jdbc.sql("SELECT id FROM hobbies WHERE slug = 'tcg'").query(UUID.class).single();
		UUID type = jdbc.sql("SELECT id FROM content_types WHERE hobby_id = :h AND set_grouping IS NOT NULL")
			.param("h", hobby)
			.query(UUID.class)
			.single();
		int seed = (int) (System.nanoTime() % 100_000) + 1000;
		BufferedImage dragon = CardPictureFixtures.card(seed);
		BufferedImage knight = CardPictureFixtures.card(seed + 1);
		String suffix = Long.toString(System.nanoTime(), 36);
		UUID knightCard = card(hobby, type, "Knight " + suffix, "PKA", "7", knight);
		UUID dragonFirst = card(hobby, type, "Dragon " + suffix, "PKA", "3", dragon);
		// Reimpresión con el mismo dibujo en otra colección
		UUID dragonReprint = card(hobby, type, "Dragon " + suffix, "PKB", "41", dragon);

		// La tarea programada puede haberse adelantado: lo que cuenta es que estén
		index.indexPending();
		assertThat(jdbc.sql("SELECT count(*) FROM item_pictures WHERE item_id IN (:ids) AND fine IS NOT NULL")
			.param("ids", List.of(knightCard, dragonFirst, dragonReprint))
			.query(Integer.class)
			.single()).isEqualTo(3);
		matcher.forget();

		// Sin texto: el dibujo basta si solo hay una carta con él
		String knightJson = scan(ana, CardPictureFixtures.photo(knight, 0.7f, 10, 0.015), "");
		assertThat(JsonPath.<String>read(knightJson, "$.exactItemId")).isEqualTo(knightCard.toString());
		assertThat(JsonPath.<Boolean>read(knightJson, "$.seen")).isTrue();
		assertThat(JsonPath.<String>read(knightJson, "$.items[0].id")).isEqualTo(knightCard.toString());

		// Dos con el mismo dibujo: salen las dos primero, sin dar ninguna por segura…
		String dragonJson = scan(ana, CardPictureFixtures.photo(dragon, 0.8f, 0, 0.01), "");
		assertThat(JsonPath.<Object>read(dragonJson, "$.exactItemId")).isNull();
		assertThat(JsonPath.<Boolean>read(dragonJson, "$.seen")).isFalse();
		assertThat(JsonPath.<Boolean>read(dragonJson, "$.sameArt")).isTrue();
		assertThat(JsonPath.<Boolean>read(knightJson, "$.sameArt")).isFalse();
		assertThat(JsonPath.<List<String>>read(dragonJson, "$.items[0:2].id"))
			.containsExactlyInAnyOrder(dragonFirst.toString(), dragonReprint.toString());
		// …hasta que el pie dice cuál
		String reprintJson = scan(ana, CardPictureFixtures.photo(dragon, 0.8f, 0, 0.01), "R 0041\\nPKB • EN  Ana Artist");
		assertThat(JsonPath.<String>read(reprintJson, "$.exactItemId")).isEqualTo(dragonReprint.toString());
		assertThat(JsonPath.<Boolean>read(reprintJson, "$.seen")).isTrue();

		// Una huella mal formada
		assertThat(send(ana, "{\"hobby\":\"tcg\",\"section\":\"MAGIC\",\"picture\":\"abc\"}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
	}

	private UUID card(UUID hobby, UUID type, String title, String set, String number, BufferedImage image) {
		UUID cover = images.storeImage(null, FilePurpose.ITEM_IMAGE, "card.png", png(image));
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes,
				                   cover_file_id)
				VALUES (:id, :hobby, :type, 1, :title, :slug, 'ADMIN', 'PUBLISHED', CAST(:attrs AS jsonb), :cover)
				""")
			.param("id", id)
			.param("hobby", hobby)
			.param("type", type)
			.param("title", title)
			.param("slug", "s-" + id)
			.param("attrs", "{\"game\":\"MAGIC\",\"setCode\":\"%s\",\"collectorNumber\":\"%s\"}".formatted(set, number))
			.param("cover", cover)
			.update();
		return id;
	}

	private String scan(LoggedIn who, BufferedImage photo, String footer) {
		String picture = java.util.Base64.getEncoder().encodeToString(bytes(CardPicture.query(photo)));
		MvcTestResult result = send(who, "{\"hobby\":\"tcg\",\"section\":\"MAGIC\",\"text\":\"\",\"footer\":\"" + footer
				+ "\",\"picture\":\"" + picture + "\"}");
		assertThat(result).hasStatusOk();
		try {
			return result.getResponse().getContentAsString();
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	/** Lo que manda el móvil, de vuelta a bytes: cada variante, la fina y luego la gruesa. */
	private static byte[] bytes(CardPicture.Query query) {
		byte[] all = new byte[CardPicture.VARIANTS * CardPicture.VARIANT_BYTES];
		for (int v = 0; v < CardPicture.VARIANTS; v++) {
			System.arraycopy(query.fine()[v], 0, all, v * CardPicture.VARIANT_BYTES, CardPicture.FINE_BYTES);
			System.arraycopy(query.coarse()[v], 0, all, v * CardPicture.VARIANT_BYTES + CardPicture.FINE_BYTES,
					CardPicture.COARSE_BYTES);
		}
		return all;
	}

	private MvcTestResult send(LoggedIn who, String json) {
		return mvc.post()
			.uri("/api/v1/items/scan/text")
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content(json)
			.exchange();
	}

	private static byte[] png(BufferedImage image) {
		try {
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(image, "png", out);
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
