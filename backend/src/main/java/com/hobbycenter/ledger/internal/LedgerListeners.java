package com.hobbycenter.ledger.internal;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.content.ContentEvents.ItemMerged;
import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;

/** Datos personales del cuaderno (exportación y baja) y items fusionados. */
@Component
class LedgerListeners implements PersonalDataContributor {

	private final JdbcClient jdbc;

	LedgerListeners(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public String section() {
		return "ledger";
	}

	@Override
	public Object export(UUID userId) {
		List<Map<String, Object>> trades = jdbc.sql("""
				SELECT id, traded_on, place, person, note, currency, given_cash_cents, received_cash_cents, created_at
				FROM ledger_trades WHERE user_id = :u ORDER BY traded_on, created_at
				""").param("u", userId).query().listOfRows();
		Map<Object, List<Map<String, Object>>> lines = jdbc.sql("""
				SELECT l.trade_id, l.side, l.item_id, l.title, l.quantity, l.language, l.unit_cents
				FROM ledger_trade_lines l JOIN ledger_trades t ON t.id = l.trade_id
				WHERE t.user_id = :u ORDER BY l.trade_id, l.position
				""").param("u", userId).query().listOfRows().stream().collect(Collectors.groupingBy(r -> r.remove("trade_id")));
		trades.forEach(t -> t.put("lines", lines.getOrDefault(t.remove("id"), List.of())));
		return Map.of("lots", jdbc.sql("""
				SELECT item_id, title, quantity, currency, buy_cents, bought_on, sell_cents, costs_cents, sold_on, note,
				       language, buy_value_cents, sell_value_cents, created_at
				FROM ledger_lots WHERE user_id = :u ORDER BY created_at
				""").param("u", userId).query().listOfRows(), "trades", trades);
	}

	@ApplicationModuleListener
	void on(UserAnonymized e) {
		jdbc.sql("DELETE FROM ledger_lots WHERE user_id = :u").param("u", e.userId()).update();
		jdbc.sql("DELETE FROM ledger_trades WHERE user_id = :u").param("u", e.userId()).update();
	}

	@ApplicationModuleListener
	void on(ItemMerged e) {
		jdbc.sql("UPDATE ledger_lots SET item_id = :target WHERE item_id = :source")
			.param("target", e.targetItemId())
			.param("source", e.itemId())
			.update();
		jdbc.sql("UPDATE ledger_trade_lines SET item_id = :target WHERE item_id = :source")
			.param("target", e.targetItemId())
			.param("source", e.itemId())
			.update();
	}

}
