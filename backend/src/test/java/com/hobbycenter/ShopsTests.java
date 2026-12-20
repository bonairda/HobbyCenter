package com.hobbycenter;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.jayway.jsonpath.JsonPath;

/** Tiendas gestionadas por sus miembros y cambio a la tienda desde el menú (ADR-076). */
@IntegrationTest
class ShopsTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Test
	void ownersRunTheirShopWithATeam() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn staff = auth.registerVerifyAndLogin();
		LoggedIn stranger = auth.registerVerifyAndLogin();

		MvcTestResult created = send(owner, HttpMethod.POST, "/api/v1/shops",
				"{\"name\":\"Cartas Málaga\",\"city\":\"Málaga\",\"website\":\"https://cartas.example\"}");
		assertThat(created).hasStatus(HttpStatus.CREATED);
		String body = AuthTestSupport.contentOf(created.getResponse());
		String id = JsonPath.read(body, "$.id");
		String slug = JsonPath.read(body, "$.slug");
		assertThat(slug).startsWith("cartas-malaga");
		assertThat((String) JsonPath.read(body, "$.myRole")).isEqualTo("OWNER");

		// Mismo nombre: otro slug
		String second = AuthTestSupport.contentOf(send(owner, HttpMethod.POST, "/api/v1/shops",
				"{\"name\":\"Cartas Málaga\"}").getResponse());
		assertThat((String) JsonPath.read(second, "$.slug")).isNotEqualTo(slug);

		assertThat(send(owner, HttpMethod.GET, "/api/v1/me/shops", null)).bodyJson()
			.extractingPath("$[*].role")
			.asArray()
			.containsExactly("OWNER", "OWNER");

		// Página pública, sin sesión
		assertThat(mvc.get().uri("/api/v1/shops/" + slug).exchange()).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.name").isEqualTo("Cartas Málaga");
			assertThat(json).extractingPath("$.verified").isEqualTo(false);
		});

		// Equipo: un dependiente no edita ni gestiona el equipo; un extraño ni ve la tienda por id
		assertThat(send(owner, HttpMethod.PUT, "/api/v1/shops/" + id + "/members",
				"{\"username\":\"" + staff.username() + "\",\"role\":\"STAFF\"}")).hasStatus(HttpStatus.NO_CONTENT);
		// Hasta que acepta la invitación no es del equipo (ADR-193)
		assertThat(send(staff, HttpMethod.GET, "/api/v1/shops/" + id + "/members", null)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(staff, HttpMethod.GET, "/api/v1/me/shop-invitations", null)).bodyJson()
			.extractingPath("$.length()")
			.isEqualTo(1);
		assertThat(send(stranger, HttpMethod.POST, "/api/v1/me/shop-invitations/" + id + "/accept", null))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(staff, HttpMethod.POST, "/api/v1/me/shop-invitations/" + id + "/accept", null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(staff, HttpMethod.PUT, "/api/v1/shops/" + id, "{\"name\":\"Otra\"}"))
			.hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(staff, HttpMethod.PUT, "/api/v1/shops/" + id + "/members",
				"{\"username\":\"" + stranger.username() + "\",\"role\":\"STAFF\"}")).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(stranger, HttpMethod.GET, "/api/v1/shops/" + id + "/members", null))
			.hasStatus(HttpStatus.NOT_FOUND);
		assertThat(send(staff, HttpMethod.GET, "/api/v1/shops/" + id + "/members", null)).bodyJson()
			.extractingPath("$[*].username")
			.asArray()
			.containsExactlyInAnyOrder(owner.username(), staff.username());

		// El encargado sí edita
		send(owner, HttpMethod.PUT, "/api/v1/shops/" + id + "/members",
				"{\"username\":\"" + staff.username() + "\",\"role\":\"MANAGER\"}");
		assertThat(send(staff, HttpMethod.PUT, "/api/v1/shops/" + id,
				"{\"name\":\"Cartas Málaga Centro\",\"website\":\"ftp://x\"}"))
			.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		assertThat(send(staff, HttpMethod.PUT, "/api/v1/shops/" + id, "{\"name\":\"Cartas Málaga Centro\"}"))
			.bodyJson()
			.extractingPath("$.name")
			.isEqualTo("Cartas Málaga Centro");

		// Siempre queda un propietario; cada uno puede salir
		assertThat(send(owner, HttpMethod.DELETE, "/api/v1/shops/" + id + "/members/" + owner.username(), null))
			.hasStatus(HttpStatus.CONFLICT);
		assertThat(send(staff, HttpMethod.DELETE, "/api/v1/shops/" + id + "/members/" + staff.username(), null))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(send(staff, HttpMethod.GET, "/api/v1/me/shops", null)).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();

		// Menú de tienda para usuarios con sesión
		assertThat(send(owner, HttpMethod.GET, "/api/v1/me/navigation", null)).bodyJson()
			.extractingPath("$.shop[*].route")
			.asArray()
			.contains("/shop/:shop", "/shop/:shop/team");
		assertThat(mvc.get().uri("/api/v1/navigation/public").exchange()).bodyJson()
			.extractingPath("$.shop")
			.asArray()
			.isEmpty();
	}

	@Test
	void shopsAreLimitedPerOwner() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		for (int i = 0; i < 5; i++) {
			assertThat(send(owner, HttpMethod.POST, "/api/v1/shops", "{\"name\":\"Tienda " + i + "\"}"))
				.hasStatus(HttpStatus.CREATED);
		}
		assertThat(send(owner, HttpMethod.POST, "/api/v1/shops", "{\"name\":\"Una más\"}"))
			.hasStatus(HttpStatus.CONFLICT);
	}

	@Test
	void productsShowOnTheItemPageWithinThePlanLimit() {
		AuthTestSupport auth = new AuthTestSupport(mvc, mail);
		LoggedIn owner = auth.registerVerifyAndLogin();
		LoggedIn admin = auth.admin(jdbc);
		String shop = AuthTestSupport.contentOf(
				send(owner, HttpMethod.POST, "/api/v1/shops", "{\"name\":\"Juegos Centro\"}").getResponse());
		String id = JsonPath.read(shop, "$.id");
		String slug = JsonPath.read(shop, "$.slug");
		java.util.List<String> sellable = java.util.List.of(newItem("01900000-0000-7000-8000-000000000702"),
				newItem("01900000-0000-7000-8000-000000000702"));
		String unsellable = jdbc.sql("SELECT id::text FROM content_types WHERE NOT is_sellable LIMIT 1")
			.query(String.class)
			.optional()
			.map(this::newItem)
			.orElse(null);

		MvcTestResult created = send(owner, HttpMethod.POST, "/api/v1/shops/" + id + "/products",
				"{\"itemId\":\"" + sellable.get(0) + "\",\"priceCents\":2999,\"stock\":3,\"condition\":\"MINT\"}");
		assertThat(created).hasStatus(HttpStatus.CREATED);
		if (unsellable != null) {
			assertThat(send(owner, HttpMethod.POST, "/api/v1/shops/" + id + "/products",
					"{\"itemId\":\"" + unsellable + "\",\"priceCents\":100,\"stock\":1}"))
				.hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
		}

		// En la ficha del item y en la página pública de la tienda, sin sesión
		assertThat(mvc.get().uri("/api/v1/items/" + sellable.get(0) + "/shop-offers").exchange()).bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$[*].shopSlug").asArray().contains(slug);
				assertThat(json).extractingPath("$[0].priceCents").isEqualTo(2999);
			});
		assertThat(mvc.get().uri("/api/v1/shops/" + slug + "/catalog").exchange()).bodyJson()
			.extractingPath("$[0].item.id")
			.isEqualTo(sellable.get(0));

		// Sin existencias deja de verse
		String productId = JsonPath.read(AuthTestSupport.contentOf(created.getResponse()), "$.id");
		send(owner, HttpMethod.PUT, "/api/v1/shops/" + id + "/products/" + productId,
				"{\"itemId\":\"" + sellable.get(0) + "\",\"priceCents\":2999,\"stock\":0}");
		assertThat(mvc.get().uri("/api/v1/shops/" + slug + "/catalog").exchange()).bodyJson()
			.extractingPath("$")
			.asArray()
			.isEmpty();

		// Plan gratuito: 20 productos
		assertThat(send(owner, HttpMethod.GET, "/api/v1/shops/" + id + "/plan", null)).bodyJson().satisfies(json -> {
			assertThat(json).extractingPath("$.pro").isEqualTo(false);
			assertThat(json).extractingPath("$.productLimit").isEqualTo(20);
			assertThat(json).extractingPath("$.products").isEqualTo(1);
		});
		jdbc.sql("""
				INSERT INTO shop_products (id, shop_id, item_id, price_cents, stock)
				SELECT gen_random_uuid(), CAST(:shop AS uuid), CAST(:item AS uuid), 100, 1 FROM generate_series(1, 19)
				""").param("shop", id).param("item", sellable.get(1)).update();
		assertThat(send(owner, HttpMethod.POST, "/api/v1/shops/" + id + "/products",
				"{\"itemId\":\"" + sellable.get(1) + "\",\"priceCents\":100,\"stock\":1}"))
			.hasStatus(HttpStatus.CONFLICT);

		// Moderación: insignia de verificada
		assertThat(send(owner, HttpMethod.GET, "/api/v1/admin/shops", null)).hasStatus(HttpStatus.FORBIDDEN);
		assertThat(send(admin, HttpMethod.GET, "/api/v1/admin/shops?verified=false&q=juegos", null)).bodyJson()
			.extractingPath("$[*].slug")
			.asArray()
			.contains(slug);
		assertThat(send(admin, HttpMethod.PUT, "/api/v1/admin/shops/" + id + "/verification", "{\"verified\":true}"))
			.hasStatus(HttpStatus.NO_CONTENT);
		assertThat(mvc.get().uri("/api/v1/shops/" + slug).exchange()).bodyJson()
			.extractingPath("$.verified")
			.isEqualTo(true);
		// Suspendida: fuera de la vista pública
		send(admin, HttpMethod.PUT, "/api/v1/admin/shops/" + id + "/status", "{\"status\":\"SUSPENDED\"}");
		assertThat(mvc.get().uri("/api/v1/shops/" + slug).exchange()).hasStatus(HttpStatus.NOT_FOUND);
	}

	/** Item publicado del tipo indicado (con el hobby del tipo). */
	private String newItem(String contentTypeId) {
		java.util.UUID id = java.util.UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, :title, :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST(:type AS uuid)
				""").param("id", id).param("title", "Shop item " + id).param("slug", "s-" + id).param("type", contentTypeId)
			.update();
		return id.toString();
	}

	private MvcTestResult send(LoggedIn who, HttpMethod method, String uri, String json) {
		var request = mvc.method(method).uri(uri).header(HttpHeaders.AUTHORIZATION, who.bearer());
		if (json != null) {
			request = request.contentType(MediaType.APPLICATION_JSON).content(json);
		}
		return request.exchange();
	}

}
