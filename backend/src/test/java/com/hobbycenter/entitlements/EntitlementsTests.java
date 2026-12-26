package com.hobbycenter.entitlements;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.shared.security.CurrentUser;

/**
 * Criterio de aceptación de la Fase 2: un endpoint protegido por entitlement
 * responde 403 {@code entitlement-required} y deja pasar tras una concesión.
 */
@IntegrationTest
@Import(EntitlementsTests.TestEndpoints.class)
class EntitlementsTests {

	static final String ADMIN_EMAIL = "admin@test.hobbycenter";

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	EntitlementService entitlements;

	AuthTestSupport auth;

	@TestConfiguration
	static class TestEndpoints {

		@RestController
		static class GatedController {

			private final EntitlementService entitlements;

			GatedController(EntitlementService entitlements) {
				this.entitlements = entitlements;
			}

			/** Feature que el plan FREE no incluye (premium.test sólo existe en este test). */
			@GetMapping("/api/v1/test/premium")
			@RequiresFeature("premium.test")
			Map<String, String> premium() {
				return Map.of("ok", "yes");
			}

			/** Simula 5000 items en la colección: el límite FREE es 5000. */
			@GetMapping("/api/v1/test/add-item")
			Map<String, String> addItem() {
				entitlements.requireBelowLimit(CurrentUser.id(), "collection.max_items", 5000);
				return Map.of("ok", "yes");
			}

		}

	}

	@BeforeEach
	void setUp() {
		auth = new AuthTestSupport(mvc, mail);
		jdbc.sql("INSERT INTO features (key, type, description) VALUES ('premium.test', 'BOOLEAN', 'test') "
				+ "ON CONFLICT (key) DO NOTHING").update();
	}

	/** La versión para listas tiene que contestar lo mismo que preguntar una a una (ADR-342). */
	@Test
	void askingForManyPeopleAtOnceAnswersTheSame() {
		List<UUID> people = Stream.generate(() -> auth.registerVerifyAndLogin().username())
			.limit(4)
			.map(u -> jdbc.sql("SELECT id FROM users WHERE username = :u").param("u", u).query(UUID.class).single())
			.toList();
		UUID given = people.get(1);
		UUID takenBack = people.get(2);
		UUID expired = people.get(3);
		entitlements.grant(given, "premium.test", true, null, null, "test", given);
		entitlements.grant(takenBack, "premium.test", true, null, null, "test", takenBack);
		entitlements.grant(takenBack, "premium.test", false, null, null, "test", takenBack);
		entitlements.grant(expired, "premium.test", true, null, Instant.now().plusSeconds(60), "test", expired);
		jdbc.sql("UPDATE user_entitlements SET valid_from = now() - interval '2 days', valid_until = now() - interval '1 day' WHERE user_id = :u")
			.param("u", expired)
			.update();

		assertThat(entitlements.having(people, "premium.test")).containsExactly(given);
		for (String feature : List.of("premium.test", "collection.max_items", "shop.featured", "no.such.feature")) {
			assertThat(entitlements.having(people, feature)).as(feature)
				.containsExactlyInAnyOrderElementsOf(people.stream().filter(p -> entitlements.has(p, feature)).toList());
		}
		assertThat(entitlements.having(List.of(), "premium.test")).isEmpty();
	}

	@Test
	void gatedEndpointRequiresEntitlementUntilGranted() {
		LoggedIn user = auth.registerVerifyAndLogin();

		assertThat(mvc.get().uri("/api/v1/test/premium").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.type")
					.isEqualTo("https://hobbycenter.app/problems/entitlement-required");
				assertThat(json).extractingPath("$.feature").isEqualTo("premium.test");
			});

		LoggedIn admin = loginAdmin();
		String userId = jdbc.sql("SELECT id::text FROM users WHERE username = :u")
			.param("u", user.username())
			.query(String.class)
			.single();
		assertThat(mvc.post()
			.uri("/api/v1/admin/users/{id}/entitlements", userId)
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"featureKey\":\"premium.test\",\"enabled\":true,\"reason\":\"beta tester\"}"))
			.hasStatus(HttpStatus.CREATED)
			.bodyJson()
			.extractingPath("$.effective.features['premium.test'].source")
			.isEqualTo("GRANT");

		assertThat(mvc.get().uri("/api/v1/test/premium").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.hasStatusOk();
	}

	@Test
	void limitsAreEnforced() {
		LoggedIn user = auth.registerVerifyAndLogin();
		assertThat(mvc.get().uri("/api/v1/test/add-item").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.hasStatus(HttpStatus.FORBIDDEN)
			.bodyJson()
			.extractingPath("$.limit")
			.isEqualTo(5000);
	}

	@Test
	void everythingCanBeUnlockedAndUndone() {
		LoggedIn user = auth.registerVerifyAndLogin();
		LoggedIn admin = loginAdmin();
		String all = "/api/v1/admin/users/" + jdbc.sql("SELECT id::text FROM users WHERE username = :u")
			.param("u", user.username())
			.query(String.class)
			.single() + "/entitlements/all";
		assertThat(mvc.put().uri(all).header(HttpHeaders.AUTHORIZATION, user.bearer())).hasStatus(HttpStatus.FORBIDDEN);
		// Repetirlo no deja concesiones dobles
		assertThat(mvc.put().uri(all).header(HttpHeaders.AUTHORIZATION, admin.bearer())).hasStatusOk();
		assertThat(mvc.put().uri(all).header(HttpHeaders.AUTHORIZATION, admin.bearer())).hasStatusOk()
			.bodyJson()
			.satisfies(json -> {
				assertThat(json).extractingPath("$.effective.features[*].enabled").asArray().doesNotContain(false);
				assertThat(json).extractingPath("$.grants[?(@.featureKey == 'collection.max_items')]").asArray().hasSize(1);
			});
		assertThat(mvc.get().uri("/api/v1/test/add-item").header(HttpHeaders.AUTHORIZATION, user.bearer())).hasStatusOk();

		assertThat(mvc.delete().uri(all).header(HttpHeaders.AUTHORIZATION, admin.bearer())).hasStatusOk()
			.bodyJson()
			.extractingPath("$.grants")
			.asArray()
			.isEmpty();
		assertThat(mvc.get().uri("/api/v1/test/add-item").header(HttpHeaders.AUTHORIZATION, user.bearer()))
			.hasStatus(HttpStatus.FORBIDDEN);
	}

	@Test
	void unknownFeatureCannotBeGranted() {
		LoggedIn admin = loginAdmin();
		String adminId = jdbc.sql("SELECT id::text FROM users WHERE email = :e AND deleted_at IS NULL")
			.param("e", ADMIN_EMAIL)
			.query(String.class)
			.single();
		assertThat(mvc.post()
			.uri("/api/v1/admin/users/{id}/entitlements", adminId)
			.header(HttpHeaders.AUTHORIZATION, admin.bearer())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"featureKey\":\"nope\",\"enabled\":true}")).hasStatus(HttpStatus.BAD_REQUEST);
	}

	@Test
	void plansAreListedForAdmins() {
		LoggedIn admin = loginAdmin();
		assertThat(mvc.get().uri("/api/v1/admin/plans").header(HttpHeaders.AUTHORIZATION, admin.bearer()))
			.hasStatusOk()
			.bodyJson()
			.extractingPath("$[*].code")
			.asArray()
			.containsExactly("FREE", "PREMIUM", "PREMIUM_PLUS", "SHOP_PRO");
	}

	private LoggedIn loginAdmin() {
		boolean exists = jdbc.sql("SELECT count(*) > 0 FROM users WHERE email = :e AND deleted_at IS NULL")
			.param("e", ADMIN_EMAIL)
			.query(Boolean.class)
			.single();
		return exists
				? AuthTestSupport.toLoggedIn("bootstrapadmin", ADMIN_EMAIL,
						auth.login(ADMIN_EMAIL, AuthTestSupport.PASSWORD))
				: auth.registerVerifyAndLogin("bootstrapadmin", ADMIN_EMAIL);
	}

}
