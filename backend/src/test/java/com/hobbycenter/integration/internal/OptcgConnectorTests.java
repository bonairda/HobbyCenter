package com.hobbycenter.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import com.hobbycenter.integration.internal.CatalogConnector.ExternalHit;
import com.hobbycenter.shared.pricing.ExchangeRates;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

/** Cada versión de una carta de One Piece, con su foto y no con la de otra (ADR-356). */
class OptcgConnectorTests {

	private final Map<String, String> replies = new ConcurrentHashMap<>();

	private HttpServer server;

	private OptcgConnector connector;

	@BeforeEach
	void start() throws Exception {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", ex -> {
			String reply = replies.get(ex.getRequestURI().getPath());
			byte[] body = reply == null ? new byte[0] : reply.getBytes(StandardCharsets.UTF_8);
			ex.sendResponseHeaders(reply == null ? 404 : 200, body.length == 0 ? -1 : body.length);
			ex.getResponseBody().write(body);
			ex.close();
		});
		server.start();
		String base = "http://127.0.0.1:" + server.getAddress().getPort();
		IntegrationProperties props = new Binder(new MapConfigurationPropertySource(Map.of("i.optcg.api-url", base + "/op",
				"i.optcg.min-interval", "0ms", "i.tcgcsv.api-url", base + "/tcg", "i.tcgcsv.min-interval", "0ms")))
			.bindOrCreate("i", IntegrationProperties.class);
		connector = new OptcgConnector(props, JsonMapper.builder().build(), Clock.systemUTC(),
				org.mockito.Mockito.mock(ExchangeRates.class));
		replies.put("/op/allSetCards/", "[" + card("Nico Robin (Manga)", "OP18-031", "\"b.jpg\"") + ","
				+ card("Nico Robin", "OP18-031", "\"a.jpg\"") + ","
				+ card("Nico Robin (Alternate Art)", "OP18-031_p1", "\"p1.jpg\"") + "]");
		replies.put("/op/allSTCards/", "[]");
		replies.put("/op/allPromos/", "[" + card("Nico Robin (Event Pack)", "", "null") + "]");
		replies.put("/tcg/68/groups", """
				{"results":[{"groupId":1,"abbreviation":"OP18"},{"groupId":2,"abbreviation":"OPPR"},{"groupId":3,"abbreviation":"OP01"}]}""");
		replies.put("/tcg/68/1/products", "{\"results\":[" + product(10, "Nico Robin", 1) + "," + product(11, "Nico Robin (Manga)", 1)
				+ "," + product(12, "Nico Robin (Alternate Art)", 1) + "]}");
		replies.put("/tcg/68/2/products", "{\"results\":[" + product(13, "Nico Robin (Event Pack)", 1) + "]}");
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private static String card(String name, String imageId, String image) {
		return """
				{"card_set_id":"OP18-031","card_name":"%s","set_name":"The Dominance of God","set_id":"OP-18",
				 "card_image_id":"%s","card_image":%s}""".formatted(name, imageId, image);
	}

	private static String product(int id, String name, int images) {
		return """
				{"productId":%d,"name":"%s","imageCount":%d,"extendedData":[{"name":"Number","value":"OP18-031"}]}"""
			.formatted(id, name, images);
	}

	private Map<String, ExternalHit> robins() {
		return connector.search(Map.of(), Map.of(), "robin", 10)
			.stream()
			.collect(java.util.stream.Collectors.toMap(h -> h.title() + "/" + h.number(), h -> h));
	}

	private static String photo(int id) {
		return "https://tcgplayer-cdn.tcgplayer.com/product/" + id + "_in_1000x1000.jpg";
	}

	@Test
	void versionsThatShareAnImageGetTheirOwn() {
		Map<String, ExternalHit> robins = robins();
		assertThat(robins).containsOnlyKeys("Nico Robin/OP18-031", "Nico Robin (Manga)/OP18-031_2",
				"Nico Robin (Alternate Art)/OP18-031_p1", "Nico Robin (Event Pack)/OP18-031");
		assertThat(robins.get("Nico Robin (Manga)/OP18-031_2").coverUrl()).isEqualTo(photo(11));
		assertThat(robins.get("Nico Robin/OP18-031").coverUrl()).isEqualTo(photo(10));
		assertThat(robins.get("Nico Robin (Alternate Art)/OP18-031_p1").coverUrl()).as("la suya ya estaba bien").isEqualTo("p1.jpg");
		assertThat(robins.get("Nico Robin (Event Pack)/OP18-031").coverUrl()).as("no tenía").isEqualTo(photo(13));
	}

	@Test
	void withoutTheOtherSourceNoCardGetsAnotherOnesArt() {
		replies.remove("/tcg/68/groups");
		Map<String, ExternalHit> robins = robins();
		assertThat(robins.get("Nico Robin (Manga)/OP18-031_2").coverUrl()).isNull();
		assertThat(robins.get("Nico Robin/OP18-031").coverUrl()).isEqualTo("a.jpg");
	}

	@Test
	void anImageThatDoesNotExistYetIsNotUsed() {
		replies.put("/tcg/68/1/products", "{\"results\":[" + product(11, "Nico Robin (Manga)", 0) + "]}");
		assertThat(robins().get("Nico Robin (Manga)/OP18-031_2").coverUrl()).isNull();
	}

}
