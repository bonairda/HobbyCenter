package com.hobbycenter.files.internal;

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
import com.hobbycenter.TestStorageConfiguration.InMemoryObjectStorage;
import com.jayway.jsonpath.JsonPath;

/** Files: miniaturas, cuota del plan, subidas por hora y borrado de ficheros huérfanos. */
@IntegrationTest
class FilesMaintenanceTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	FilesMaintenance maintenance;

	@Autowired
	InMemoryObjectStorage storage;

	@Test
	void thumbnailsQuotaRateAndOrphans() throws IOException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		String anaId = JsonPath.read(AuthTestSupport.contentOf(mvc.get().uri("/api/v1/me")
			.header(HttpHeaders.AUTHORIZATION, ana.bearer())
			.exchange()
			.getResponse()), "$.id");

		// Imagen grande: miniatura de 480 px; la pequeña no la necesita
		String big = upload(ana, image(1200, 800));
		String small = upload(ana, image(40, 30));
		String thumbKey = jdbc.sql("SELECT thumb_key FROM files WHERE id = CAST(:id AS uuid)").param("id", big)
			.query(String.class)
			.single();
		assertThat(thumbKey).startsWith("thumbs/item-image/").endsWith(".png");
		assertThat(storage.contains("hobbycenter", thumbKey)).isTrue();
		assertThat(mvc.get().uri("/api/v1/files/" + big + "?size=thumb").exchange().getResponse().getHeader("Location"))
			.contains(thumbKey);
		assertThat(mvc.get().uri("/api/v1/files/" + small + "?size=thumb").exchange().getResponse().getHeader("Location"))
			.doesNotContain("thumbs/");

		// Ficheros antiguos: los que nadie usa se borran; el que usa un item se queda
		jdbc.sql("UPDATE files SET created_at = now() - interval '2 days' WHERE id IN (CAST(:a AS uuid), CAST(:b AS uuid))")
			.param("a", big)
			.param("b", small)
			.update();
		UUID item = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, cover_file_id)
				VALUES (:id, '01900000-0000-7000-8000-000000000701', '01900000-0000-7000-8000-000000000702', 1,
				        'Con portada', :slug, 'ADMIN', 'PUBLISHED', CAST(:cover AS uuid))
				""").param("id", item).param("slug", "cover-" + item).param("cover", small).update();
		String bigKey = jdbc.sql("SELECT object_key FROM files WHERE id = CAST(:id AS uuid)").param("id", big)
			.query(String.class)
			.single();
		assertThat(maintenance.removeOrphans()).isGreaterThanOrEqualTo(1);
		assertThat(deleted(big)).isTrue();
		assertThat(deleted(small)).isFalse();
		assertThat(storage.contains("hobbycenter", bigKey)).isFalse();
		assertThat(storage.contains("hobbycenter", thumbKey)).isFalse();

		// Cuota del plan (500 MB gratis) y subidas por hora
		UUID fake = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO files (id, owner_id, bucket, object_key, content_type, size_bytes, checksum_sha256, purpose, visibility)
				VALUES (:id, CAST(:o AS uuid), 'hobbycenter', :k, 'image/png', 600000000, 'x', 'ITEM_IMAGE', 'PUBLIC')
				""").param("id", fake).param("o", anaId).param("k", "fake/" + fake).update();
		assertThat(send(ana, image(10, 10))).hasStatus(HttpStatus.FORBIDDEN);
		jdbc.sql("UPDATE files SET size_bytes = 1 WHERE id = :id").param("id", fake).update();
		jdbc.sql("""
				INSERT INTO files (id, owner_id, bucket, object_key, content_type, size_bytes, checksum_sha256, purpose, visibility)
				SELECT gen_random_uuid(), CAST(:o AS uuid), 'hobbycenter', 'fake/' || gen_random_uuid(), 'image/png', 1, 'x',
				       'ITEM_IMAGE', 'PUBLIC'
				FROM generate_series(1, 60)
				""").param("o", anaId).update();
		assertThat(send(ana, image(10, 10))).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
	}

	/** Las imágenes anteriores a ADR-285: la pequeña se hace al verlas, y la miniatura PNG pasa a JPEG en su sitio. */
	@Test
	void smallImagesOfOldFilesAreMadeWhenSeen() throws Exception {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		BufferedImage photo = new BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(photo, "png", png);
		String id = upload(ana, png.toByteArray());
		assertThat(key(id, "thumb_key")).endsWith(".jpg");
		assertThat(key(id, "small_key")).startsWith("small/item-image/").endsWith(".jpg");
		assertThat(location(id, "small")).contains(key(id, "small_key"));
		// La misma dirección firmada para todos, sin volver a la base de datos (ADR-310)
		assertThat(location(id, "small")).isEqualTo(location(id, "small"));
		makesTheSmallOneOfAnOldImage(upload(ana, png.toByteArray()), png);
	}

	private void makesTheSmallOneOfAnOldImage(String id, ByteArrayOutputStream png) {
		String old = key(id, "thumb_key").replace(".jpg", ".png");
		storage.put("hobbycenter", old, png.toByteArray(), "image/png");
		jdbc.sql("UPDATE files SET small_key = NULL, thumb_key = :t WHERE id = CAST(:id AS uuid)")
			.param("t", old)
			.param("id", id)
			.update();
		assertThat(location(id, "small")).contains(old);
		org.awaitility.Awaitility.await().until(() -> key(id, "small_key") != null);
		assertThat(location(id, "small")).contains("small/item-image/");
		assertThat(key(id, "thumb_key")).isEqualTo(old);
		assertThat(FileService.ImageKind.detect(storage.get("hobbycenter", old))).contains(FileService.ImageKind.JPEG);
	}

	private String location(String id, String size) {
		return mvc.get().uri("/api/v1/files/" + id + "?size=" + size).exchange().getResponse().getHeader("Location");
	}

	private String key(String id, String column) {
		return (String) jdbc.sql("SELECT " + column + " FROM files WHERE id = CAST(:id AS uuid)")
			.param("id", id)
			.query()
			.singleRow()
			.get(column);
	}

	private boolean deleted(String id) {
		return jdbc.sql("SELECT deleted_at IS NOT NULL FROM files WHERE id = CAST(:id AS uuid)").param("id", id)
			.query(Boolean.class)
			.single();
	}

	private String upload(LoggedIn who, byte[] png) {
		MvcTestResult r = send(who, png);
		assertThat(r).hasStatus(HttpStatus.CREATED);
		return JsonPath.read(AuthTestSupport.contentOf(r.getResponse()), "$.id");
	}

	private MvcTestResult send(LoggedIn who, byte[] png) {
		return mvc.post()
			.uri("/api/v1/files?purpose=ITEM_IMAGE")
			.multipart()
			.file(new MockMultipartFile("file", "x.png", MediaType.IMAGE_PNG_VALUE, png))
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.exchange();
	}

	private static byte[] image(int w, int h) throws IOException {
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return out.toByteArray();
	}

}
