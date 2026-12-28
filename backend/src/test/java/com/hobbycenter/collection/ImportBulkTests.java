package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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
import com.jayway.jsonpath.JsonPath;

/**
 * Importar desde otras apps y edición en bloque (ADR-105): una exportación de BoardGameGeek se
 * reconoce y se empareja con el catálogo (notas a 1-10, «para intercambiar»); la edición en bloque
 * aplica la acción a cada item y devuelve los fallos con su item.
 */
@IntegrationTest
class ImportBulkTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void importsABoardGameGeekExport() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String tag = UUID.randomUUID().toString().substring(0, 8);
		UUID game = item("Juego bgg " + tag);
		String csv = """
				objectname,objectid,rating,numplays,own,fortrade,want,wanttobuy,prevowned,wishlist,wishlistpriority,comment
				Juego bgg %s,1,7.5,3,1,1,0,0,0,0,,Muy bueno
				""".formatted(tag);
		String body = "{\"hobby\":\"gaming\",\"csv\":" + json(csv) + "}";
		String preview = body(send(ana, "POST", "/api/v1/me/items/import/preview", body));
		assertThat(JsonPath.<String>read(preview, "$.source")).isEqualTo("BGG");
		assertThat(JsonPath.<String>read(preview, "$.rows[0].candidate.itemId")).isEqualTo(game.toString());
		assertThat(JsonPath.<Integer>read(preview, "$.rows[0].data.personalRating")).isEqualTo(8);
		assertThat(JsonPath.<Boolean>read(preview, "$.rows[0].data.forTrade")).isTrue();

		Object data = JsonPath.read(preview, "$.rows[0].data");
		String apply = "{\"rows\":[{\"itemId\":\"%s\",\"data\":%s}]}".formatted(game,
				com.jayway.jsonpath.internal.JsonFormatter.prettyPrint(net.minidev.json.JSONValue.toJSONString(data)));
		assertThat(send(ana, "POST", "/api/v1/me/items/import", apply)).bodyJson().extractingPath("$.saved").isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/items/" + game, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.inCollection").isEqualTo(true);
			assertThat(json).extractingPath("$.forTrade").isEqualTo(true);
			assertThat(json).extractingPath("$.notes").isEqualTo("Muy bueno");
		});
	}

	/** Se deja de ofrecer a quien ya los ha traído o ha dicho que no, y cada tipo por su lado (ADR-352). */
	@Test
	void theImportOfferGoesAwayPerKindOfData() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		String games = "/api/v1/me/items/import/pending?hobby=gaming";
		String anime = "/api/v1/me/items/import/pending?hobby=anime-manga";
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", games, null)), "$")).isNotEmpty();
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", anime, null)), "$")).contains("ANIME", "MANGA");

		UUID game = item("Juego traído " + UUID.randomUUID());
		assertThat(send(ana, "POST", "/api/v1/me/items/import",
				"{\"rows\":[{\"itemId\":\"%s\",\"data\":{\"inCollection\":true}}]}".formatted(game)))
			.hasStatusOk();
		assertThat(body(send(ana, "GET", games, null))).isEqualTo("[]");

		// Los demás datos se siguen ofreciendo, y «Ahora no» vale solo para lo que se estaba viendo
		assertThat(send(ana, "POST", "/api/v1/me/items/import/dismiss",
				"{\"hobby\":\"anime-manga\",\"section\":\"ANIME\"}")).hasStatus(204);
		assertThat(body(send(ana, "GET", anime + "&section=ANIME", null))).isEqualTo("[]");
		assertThat(JsonPath.<List<String>>read(body(send(ana, "GET", anime + "&section=MANGA", null)), "$"))
			.containsExactly("MANGA");
	}

	@Test
	void bulkEditAppliesToEachItem() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID a = item("Bloque A " + UUID.randomUUID());
		UUID b = item("Bloque B " + UUID.randomUUID());
		UUID w = item("Bloque deseo " + UUID.randomUUID());
		send(ana, "PUT", "/api/v1/me/items/" + a, "{\"inCollection\":true}");
		send(ana, "PUT", "/api/v1/me/items/" + b, "{\"inCollection\":true}");
		send(ana, "PUT", "/api/v1/me/items/" + w, "{\"inWishlist\":true}");

		assertThat(send(ana, "POST", "/api/v1/me/items/bulk",
				"{\"itemIds\":[\"%s\",\"%s\"],\"action\":\"STATUS\",\"trackingStatus\":\"COMPLETED\"}".formatted(a, b)))
			.bodyJson()
			.extractingPath("$.done")
			.isEqualTo(2);
		send(ana, "POST", "/api/v1/me/items/bulk",
				"{\"itemIds\":[\"%s\",\"%s\"],\"action\":\"ATTRIBUTE\",\"attributeName\":\"Ubicación\",\"attributeValue\":\"Estantería 2\"}"
					.formatted(a, b));
		assertThat(send(ana, "GET", "/api/v1/me/items/" + b, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.trackingStatus").isEqualTo("COMPLETED");
			assertThat(json).extractingPath("$.customAttributes['Ubicación']").isEqualTo("Estantería 2");
		});

		// «Para intercambiar» no vale para lo que solo está en la wishlist
		String outcome = body(send(ana, "POST", "/api/v1/me/items/bulk",
				"{\"itemIds\":[\"%s\",\"%s\"],\"action\":\"FOR_TRADE\",\"forTrade\":true}".formatted(a, w)));
		assertThat(JsonPath.<Integer>read(outcome, "$.done")).isEqualTo(1);
		assertThat(JsonPath.<List<String>>read(outcome, "$.failures[*].error")).containsExactly("not-in-collection");

		assertThat(send(ana, "POST", "/api/v1/me/items/bulk",
				"{\"itemIds\":[\"%s\"],\"action\":\"REMOVE\"}".formatted(a))).bodyJson().extractingPath("$.done").isEqualTo(1);
		assertThat(send(ana, "GET", "/api/v1/me/items/" + a, null)).bodyJson()
			.extractingPath("$.exists")
			.isEqualTo(false);
		assertThat(send(ana, "POST", "/api/v1/me/items/bulk", "{\"itemIds\":[],\"action\":\"REMOVE\"}")).hasStatus(400);
	}

	private static String json(String s) {
		return net.minidev.json.JSONValue.toJSONString(s);
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "ib-" + id).update();
		return id;
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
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
