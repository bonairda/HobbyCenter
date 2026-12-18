package com.hobbycenter.collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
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

/** ADR-167: donar a la lista de otra persona algo de la propia colección. */
@IntegrationTest
class DonationsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void aDonationLeavesTheDonorAndArrivesWhenConfirmed() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID card = item("Carta para Ana");
		UUID other = item("Otra carta");
		String list = id(send(ana, "POST", "/api/v1/me/lists", "{\"name\":\"Me faltan\"}"));
		send(ana, "PUT", "/api/v1/me/lists/" + list + "/items/" + card, "{}");
		String donations = "/api/v1/lists/" + list + "/donations";

		// Solo lo que tiene en su colección, y que está en la lista
		assertThat(send(bob, "POST", donations, "{\"itemId\":\"" + card + "\"}")).hasStatus(422);
		send(bob, "PUT", "/api/v1/me/items/" + card, "{\"inCollection\":true}");
		send(bob, "PUT", "/api/v1/me/items/" + other, "{\"inCollection\":true}");
		assertThat(send(bob, "POST", donations, "{\"itemId\":\"" + other + "\"}")).hasStatus(404);
		assertThat(send(ana, "POST", donations, "{\"itemId\":\"" + card + "\"}")).hasStatus(422);

		// Ofrecida: sale de la colección de Bob y Ana lo ve para confirmarlo
		MvcTestResult offered = send(bob, "POST", donations, "{\"itemId\":\"" + card + "\"}");
		assertThat(offered).hasStatus(201).bodyJson().extractingPath("$.status").isEqualTo("PENDING");
		String donation = id(offered);
		assertThat(send(bob, "POST", donations, "{\"itemId\":\"" + card + "\"}")).hasStatus(422);
		assertThat(inCollection(bob, card)).isFalse();
		assertThat(send(ana, "GET", donations, null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$[0].donorUsername").isEqualTo(bob.username());
			assertThat(json).extractingPath("$[0].canConfirm").isEqualTo(true);
		});
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(types(ana)).contains("DONATION_OFFERED"));

		// Solo Ana confirma; entonces entra en su colección
		assertThat(send(bob, "POST", "/api/v1/donations/" + donation + "/received", null)).hasStatus(404);
		assertThat(send(ana, "POST", "/api/v1/donations/" + donation + "/received", null)).hasStatusOk()
			.bodyJson()
			.extractingPath("$.status")
			.isEqualTo("RECEIVED");
		assertThat(inCollection(ana, card)).isTrue();
		assertThat(send(ana, "POST", "/api/v1/donations/" + donation + "/cancel", "{}")).hasStatus(409);
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(types(bob)).contains("DONATION_RECEIVED"));
	}

	@Test
	void whenItIsCancelledTheDonorSaysWhetherTheyStillHaveIt() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn ana = auth.registerVerifyAndLogin();
		LoggedIn bob = auth.registerVerifyAndLogin();
		UUID card = item("Carta devuelta");
		String list = id(send(ana, "POST", "/api/v1/me/lists", "{\"name\":\"Busco\"}"));
		send(ana, "PUT", "/api/v1/me/lists/" + list + "/items/" + card, "{}");
		send(bob, "PUT", "/api/v1/me/items/" + card, "{\"inCollection\":true}");
		String donations = "/api/v1/lists/" + list + "/donations";

		// La cancela Ana: Bob decide después; sí la tiene, vuelve a su colección
		String first = id(send(bob, "POST", donations, "{\"itemId\":\"" + card + "\"}"));
		assertThat(send(ana, "POST", "/api/v1/donations/" + first + "/cancel", null)).hasStatusOk();
		assertThat(send(bob, "GET", "/api/v1/me/donations/waiting", null)).bodyJson()
			.extractingPath("$[*].id")
			.isEqualTo(List.of(first));
		assertThat(send(ana, "POST", "/api/v1/donations/" + first + "/decision", "{\"stillHas\":true}")).hasStatus(404);
		assertThat(send(bob, "POST", "/api/v1/donations/" + first + "/decision", "{\"stillHas\":true}")).hasStatusOk()
			.bodyJson()
			.extractingPath("$.stillHas")
			.isEqualTo(true);
		assertThat(inCollection(bob, card)).isTrue();
		assertThat(send(bob, "POST", "/api/v1/donations/" + first + "/decision", "{\"stillHas\":true}")).hasStatus(404);
		await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(types(bob)).contains("DONATION_CANCELLED"));

		// La cancela Bob: dice en el momento que ya no la tiene, y se queda fuera
		String second = id(send(bob, "POST", donations, "{\"itemId\":\"" + card + "\"}"));
		assertThat(send(bob, "POST", "/api/v1/donations/" + second + "/cancel", "{}")).hasStatus(400);
		assertThat(send(bob, "POST", "/api/v1/donations/" + second + "/cancel", "{\"stillHas\":false}")).hasStatusOk();
		assertThat(inCollection(bob, card)).isFalse();
		assertThat(send(bob, "GET", "/api/v1/me/donations/waiting", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(0);

		// Si se borra la lista, lo pendiente se cancela y Bob decide
		send(bob, "PUT", "/api/v1/me/items/" + card, "{\"inCollection\":true}");
		String third = id(send(bob, "POST", donations, "{\"itemId\":\"" + card + "\"}"));
		send(ana, "DELETE", "/api/v1/me/lists/" + list, null);
		assertThat(send(bob, "GET", "/api/v1/me/donations/waiting", null)).bodyJson()
			.extractingPath("$[*].id")
			.isEqualTo(List.of(third));
	}

	private boolean inCollection(LoggedIn who, UUID item) {
		return JsonPath.read(body(send(who, "GET", "/api/v1/me/items/" + item, null)), "$.inCollection");
	}

	private UUID item(String title) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000702' AS uuid)
				""").param("id", id).param("title", title).param("slug", "don-" + id).update();
		return id;
	}

	private List<String> types(LoggedIn who) {
		return JsonPath.read(body(send(who, "GET", "/api/v1/me/notifications", null)), "$.content[*].type");
	}

	private static String id(MvcTestResult r) {
		return JsonPath.read(body(r), "$.id");
	}

	private static String body(MvcTestResult r) {
		try {
			return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
		}
		catch (java.io.UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
		}
	}

	private MvcTestResult send(LoggedIn who, String method, String uri, String json) {
		var request = switch (method) {
			case "POST" -> mvc.post().uri(uri);
			case "PUT" -> mvc.put().uri(uri);
			case "PATCH" -> mvc.patch().uri(uri);
			case "DELETE" -> mvc.delete().uri(uri);
			default -> mvc.get().uri(uri);
		};
		request = request.header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
