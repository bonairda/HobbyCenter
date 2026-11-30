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

/**
 * Series por completar (ADR-101): con un item de una serie en la colección aparece la serie, con lo
 * que falta; «contiene» cuenta igual que «forma parte de»; y lo que falta se puede pasar a la
 * wishlist de una vez.
 */
@IntegrationTest
class SeriesTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void showsProgressAndWishlistsTheMissingOnes() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String tag = UUID.randomUUID().toString().substring(0, 8);
		UUID saga = item("Saga " + tag);
		UUID one = item("Tomo 1 " + tag);
		UUID two = item("Tomo 2 " + tag);
		UUID three = item("Tomo 3 " + tag);
		relation(one, saga, "PART_OF", 1);
		relation(two, saga, "PART_OF", 2);
		relation(saga, three, "CONTAINS", 3);

		assertThat(send(ana, "GET", "/api/v1/me/series", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(0);

		send(ana, "PUT", "/api/v1/me/items/" + one, "{\"inCollection\":true}");
		send(ana, "PUT", "/api/v1/me/items/" + two, "{\"inWishlist\":true}");
		assertThat(send(ana, "GET", "/api/v1/me/series", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.length()").isEqualTo(1);
			assertThat(json).extractingPath("$[0].series.id").isEqualTo(saga.toString());
			assertThat(json).extractingPath("$[0].owned").isEqualTo(1);
			assertThat(json).extractingPath("$[0].total").isEqualTo(3);
			assertThat(json).extractingPath("$[0].missing[0].item.id").isEqualTo(two.toString());
			assertThat(json).extractingPath("$[0].missing[0].inWishlist").isEqualTo(true);
			assertThat(json).extractingPath("$[0].missing[1].item.id").isEqualTo(three.toString());
		});

		// Solo falta añadir el tomo 3 (el 2 ya estaba en la wishlist)
		assertThat(send(ana, "POST", "/api/v1/me/series/" + saga + "/wishlist", null)).bodyJson()
			.extractingPath("$.added")
			.isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/items/" + three, null)).bodyJson()
			.extractingPath("$.inWishlist")
			.isEqualTo(true);
		assertThat(send(ana, "POST", "/api/v1/me/series/" + UUID.randomUUID() + "/wishlist", null)).hasStatus(404);
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "ser-" + id).update();
		return id;
	}

	private void relation(UUID source, UUID target, String type, int order) {
		jdbc.sql("""
				INSERT INTO item_relations (id, source_item_id, target_item_id, relation_type, sort_order)
				VALUES (:id, :s, :t, :type, :o)
				""").param("id", UUID.randomUUID()).param("s", source).param("t", target).param("type", type)
			.param("o", order).update();
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request = request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
