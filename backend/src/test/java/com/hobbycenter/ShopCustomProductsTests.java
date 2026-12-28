package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/**
 * Productos propios de las tiendas (ADR-140): un pack o un lote que no es una ficha del catálogo,
 * con su nombre, hobby, sección, descripción y fotos; se vende y se pide como cualquier otro.
 */
@IntegrationTest
class ShopCustomProductsTests {

	private static final String CARD_TYPE = "01900000-0000-7000-8000-000000000902";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void sellAPackThatIsNotInTheCatalog() throws IOException {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn buyer = auth.registerVerifyAndLogin();
		String tag = UUID.randomUUID().toString().substring(0, 8);
		// Las cartas se dividen por juego: un pack es de uno
		card("Magic " + tag, "MAGIC");
		card("Pokémon " + tag, "POKEMON");
		String shopId = JsonPath.read(body(send(owner, HttpMethod.POST, "/api/v1/shops",
				"{\"name\":\"Packs " + tag + "\"}")), "$.id");
		String products = "/api/v1/shops/" + shopId + "/products";
		String photo = upload(owner, "LISTING_PHOTO");
		String avatar = upload(owner, "AVATAR");
		String strangerPhoto = upload(buyer, "LISTING_PHOTO");

		// Sin item hacen falta nombre, un hobby activo y, en las cartas, el juego
		assertThat(send(owner, HttpMethod.POST, products, "{\"priceCents\":1500,\"stock\":3}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(owner, HttpMethod.POST, products,
				"{\"title\":\"Pack\",\"hobby\":\"no-existe\",\"priceCents\":1500,\"stock\":3}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		assertThat(send(owner, HttpMethod.POST, products,
				"{\"title\":\"Pack\",\"hobby\":\"tcg\",\"priceCents\":1500,\"stock\":3}"))
			.hasStatus(HttpStatus.BAD_REQUEST);
		// Las fotos, imágenes de anuncio propias
		for (String bad : List.of(avatar, strangerPhoto)) {
			assertThat(send(owner, HttpMethod.POST, products, pack(tag, bad, "Diez sobres"))).hasStatus(
					HttpStatus.UNPROCESSABLE_CONTENT);
		}

		MvcTestResult created = send(owner, HttpMethod.POST, products, pack(tag, photo, "Diez sobres"));
		assertThat(created).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.custom").isEqualTo(true);
			assertThat(json).extractingPath("$.item.id").isNull();
			assertThat(json).extractingPath("$.item.title").isEqualTo("Pack de sobres " + tag);
			assertThat(json).extractingPath("$.item.hobby").isEqualTo("tcg");
			assertThat(json).extractingPath("$.item.coverUrl").isEqualTo("/api/v1/files/" + photo + "?size=thumb");
			assertThat(json).extractingPath("$.section").isEqualTo("POKEMON");
			assertThat(json).extractingPath("$.description").isEqualTo("Diez sobres");
			assertThat(json).extractingPath("$.photoUrls").isEqualTo(List.of("/api/v1/files/" + photo));
		});
		String productId = JsonPath.read(body(created), "$.id");

		// Se edita su texto y su precio; la foto sigue siendo suya
		assertThat(send(owner, HttpMethod.PUT, products + "/" + productId,
				pack(tag, photo, "Doce sobres").replace("1500", "1800"))).bodyJson().satisfies(json -> {
					assertThat(json).extractingPath("$.description").isEqualTo("Doce sobres");
					assertThat(json).extractingPath("$.priceCents").isEqualTo(1800);
				});

		// En el mercado sale en su juego y no en otro
		assertThat(mvc.get().uri("/api/v1/shop-offers?hobby=tcg&section=POKEMON&q=" + tag).exchange()).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.content[*].productId").isEqualTo(List.of(productId));
				assertThat(json).extractingPath("$.content[0].item.id").isNull();
				assertThat(json).extractingPath("$.content[0].item.title").isEqualTo("Pack de sobres " + tag);
			});
		assertThat(mvc.get().uri("/api/v1/shop-offers?hobby=tcg&section=MAGIC&q=" + tag).exchange()).bodyJson()
			.extractingPath("$.totalElements")
			.isEqualTo(0);

		// Se compra como cualquier producto y el pedido lleva su nombre y su foto
		MvcTestResult order = send(buyer, HttpMethod.POST, products + "/" + productId + "/orders",
				"{\"quantity\":2,\"fulfilment\":\"PICKUP\",\"paymentMethod\":\"IN_STORE\"}");
		assertThat(order).hasStatus(HttpStatus.CREATED).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.item.id").isNull();
			assertThat(json).extractingPath("$.item.title").isEqualTo("Pack de sobres " + tag);
			assertThat(json).extractingPath("$.item.coverUrl").isEqualTo("/api/v1/files/" + photo + "?size=thumb");
		});
		String orderId = JsonPath.read(body(order), "$.id");
		assertThat(send(owner, HttpMethod.POST, "/api/v1/reservations/" + orderId + "/paid", null)).hasStatusOk();
		assertThat(send(owner, HttpMethod.POST, "/api/v1/reservations/" + orderId + "/complete", null)).hasStatusOk();
		assertThat(jdbc.sql("SELECT stock FROM shop_products WHERE id = CAST(:id AS uuid)").param("id", productId)
			.query(Integer.class).single()).isEqualTo(1);

		// La foto no es un fichero huérfano mientras el producto la use
		assertThat(jdbc.sql("""
				SELECT count(*) FROM shop_products p, jsonb_array_elements_text(p.photo_file_ids) f(id)
				WHERE f.id = :photo
				""").param("photo", photo).query(Long.class).single()).isEqualTo(1L);

		// Si llega al catálogo, pasa a ser ese item, con su pedido (ADR-355)
		UUID item = card("Sobres oficiales " + tag, "POKEMON");
		String link = "{\"itemId\":\"" + item + "\",\"priceCents\":1800,\"stock\":1}";
		assertThat(send(buyer, HttpMethod.PUT, products + "/" + productId, link)).hasStatus(HttpStatus.NOT_FOUND);
		for (int i = 0; i < 2; i++) {
			assertThat(send(owner, HttpMethod.PUT, products + "/" + productId, link)).hasStatusOk().bodyJson()
				.satisfies(json -> {
					assertThat(json).extractingPath("$.custom").isEqualTo(false);
					assertThat(json).extractingPath("$.item.id").isEqualTo(item.toString());
					assertThat(json).extractingPath("$.item.title").isEqualTo("Sobres oficiales " + tag);
				});
		}
		assertThat(mvc.get().uri("/api/v1/items/" + item + "/shop-offers").exchange()).bodyJson()
			.extractingPath("$[0].productId").isEqualTo(productId);
		assertThat(jdbc.sql("SELECT item_id FROM shop_reservations WHERE id = CAST(:id AS uuid)").param("id", orderId)
			.query(UUID.class).single()).isEqualTo(item);
	}

	private static String pack(String tag, String photo, String description) {
		return "{\"title\":\"Pack de sobres " + tag + "\",\"hobby\":\"tcg\",\"section\":\"POKEMON\",\"description\":\""
				+ description + "\",\"photoFileIds\":[\"" + photo + "\"],\"priceCents\":1500,\"stock\":3}";
	}

	private UUID card(String title, String game) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status, attributes)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED', jsonb_build_object('game', :game)
				FROM content_types t WHERE t.id = CAST(:type AS uuid)
				""").param("id", id).param("title", title).param("slug", "pack-" + id).param("game", game)
			.param("type", CARD_TYPE).update();
		return id;
	}

	private String upload(LoggedIn who, String purpose) throws IOException {
		BufferedImage image = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return JsonPath.read(body(mvc.post()
			.uri("/api/v1/files?purpose=" + purpose)
			.multipart()
			.file(new MockMultipartFile("file", "pack.png", "image/png", out.toByteArray()))
			.header(HttpHeaders.AUTHORIZATION, who.bearer())
			.exchange()), "$.id");
	}

	private static String body(MvcTestResult result) {
		return AuthTestSupport.contentOf(result.getResponse());
	}

	private MvcTestResult send(LoggedIn who, HttpMethod method, String uri, String json) {
		var request = mvc.method(method).uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
