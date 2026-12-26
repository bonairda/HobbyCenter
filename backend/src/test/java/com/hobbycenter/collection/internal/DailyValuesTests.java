package com.hobbycenter.collection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import com.hobbycenter.AuthTestSupport;
import com.hobbycenter.AuthTestSupport.LoggedIn;
import com.hobbycenter.IntegrationTest;
import com.hobbycenter.TestMailConfiguration.RecordingEmailSender;
import com.hobbycenter.content.ItemCatalog;

/** El valor de cada colección queda apuntado todos los días, aunque nadie entre (ADR-181). */
@IntegrationTest
class DailyValuesTests {

	@Autowired
	MockMvcTester mvc;

	@Autowired
	RecordingEmailSender mail;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	UserItemRepository userItems;

	@Autowired
	ValuationService valuation;

	@Autowired
	Clock clock;

	@Autowired
	ItemCatalog catalog;

	@Test
	void recordsTheDayAndRepeatsItWhenPricesChange() {
		LoggedIn ana = new AuthTestSupport(mvc, mail).registerVerifyAndLogin();
		UUID card = card(1000);
		assertThat(mvc.put().uri("/api/v1/me/items/" + card).header("Authorization", ana.bearer())
			.contentType("application/json").content("{\"inCollection\":true,\"quantity\":2}")).hasStatusOk();

		UUID cents = card(20);
		assertThat(mvc.put().uri("/api/v1/me/items/" + cents).header("Authorization", ana.bearer())
			.contentType("application/json").content("{\"inWishlist\":true}")).hasStatusOk();
		jdbc.sql("UPDATE user_items SET in_collection = true, quantity = 1 WHERE item_id = :c").param("c", cents).update();
		Map<UUID, Instant> asked = new HashMap<>();
		new DailyValues(userItems, valuation, (items, before) -> {
			items.forEach(i -> asked.put(i, before));
			return 0;
		}, catalog, clock, java.util.List.of(),
				org.mockito.Mockito.mock(CopyService.class), org.mockito.Mockito.mock(WishlistAlertService.class)).run();
		// Lo que vale céntimos se mira cada semana, no cada noche (ADR-187)
		assertThat(asked).containsKey(card);
		assertThat(asked.get(cents)).isEqualTo(asked.get(card).minus(java.time.Duration.ofDays(6)));
		jdbc.sql("DELETE FROM user_items WHERE item_id = :c").param("c", cents).update();
		new DailyValues(userItems, valuation, (items, before) -> 1, catalog, clock, java.util.List.of(),
				org.mockito.Mockito.mock(CopyService.class), org.mockito.Mockito.mock(WishlistAlertService.class)).run();
		assertThat(today(card)).isEqualTo(2000);

		// Ya apuntado y sin precios nuevos no se repite; con precios nuevos, sí
		price(card, 1500);
		new DailyValues(userItems, valuation, (items, before) -> 0, catalog, clock, java.util.List.of(),
				org.mockito.Mockito.mock(CopyService.class), org.mockito.Mockito.mock(WishlistAlertService.class)).run();
		assertThat(today(card)).isEqualTo(2000);
		new DailyValues(userItems, valuation, (items, before) -> 1, catalog, clock, java.util.List.of(),
				org.mockito.Mockito.mock(CopyService.class), org.mockito.Mockito.mock(WishlistAlertService.class)).run();
		assertThat(today(card)).isEqualTo(3000);
	}

	/** Cuenta desde las últimas 3:00 UTC: si el servidor estaba apagado a esa hora, se recupera al encenderlo. */
	@Test
	void asksForWhatWasNotSeenSinceLastNight() {
		List<Instant> asked = new ArrayList<>();
		for (String now : List.of("2026-12-20T02:10:00Z", "2026-12-20T03:10:00Z", "2026-12-20T22:10:00Z")) {
			List<Instant> run = new ArrayList<>();
			new DailyValues(userItems, valuation, (items, before) -> {
				run.add(before);
				return 0;
			}, catalog, Clock.fixed(Instant.parse(now), ZoneOffset.UTC), List.of(),
				org.mockito.Mockito.mock(CopyService.class), org.mockito.Mockito.mock(WishlistAlertService.class)).run();
			asked.add(run.getFirst());
		}
		assertThat(asked).containsExactly(Instant.parse("2026-12-19T03:00:00Z"), Instant.parse("2026-12-20T03:00:00Z"),
				Instant.parse("2026-12-20T03:00:00Z"));
	}

	private long today(UUID card) {
		return jdbc.sql("""
				SELECT s.value_cents FROM collection_value_snapshots s JOIN user_items u ON u.user_id = s.user_id
				WHERE u.item_id = :card AND s.day = :day
				""").param("card", card).param("day", LocalDate.now(clock)).query(Long.class).single();
	}

	private UUID card(int cents) {
		UUID id = UUID.randomUUID();
		jdbc.sql("""
				INSERT INTO items (id, hobby_id, content_type_id, schema_version, title, slug, origin, status)
				SELECT :id, t.hobby_id, t.id, 1, 'Carta diaria', :slug, 'ADMIN', 'PUBLISHED' FROM content_types t
				WHERE t.id = CAST('01900000-0000-7000-8000-000000000902' AS uuid)
				""").param("id", id).param("slug", "daily-" + id).update();
		price(id, cents);
		return id;
	}

	private void price(UUID card, int cents) {
		jdbc.sql("UPDATE items SET attributes = attributes || jsonb_build_object('marketPrice', jsonb_build_object('amount', :c, 'currency', 'EUR')) WHERE id = :id")
			.param("c", cents)
			.param("id", card)
			.update();
	}

}
