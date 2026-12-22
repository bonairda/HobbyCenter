package com.hobbycenter.ledger.internal;

import java.util.UUID;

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
		return jdbc.sql("""
				SELECT item_id, title, quantity, currency, buy_cents, bought_on, sell_cents, costs_cents, sold_on, note, created_at
				FROM ledger_lots WHERE user_id = :u ORDER BY created_at
				""").param("u", userId).query().listOfRows();
	}

	@ApplicationModuleListener
	void on(UserAnonymized e) {
		jdbc.sql("DELETE FROM ledger_lots WHERE user_id = :u").param("u", e.userId()).update();
	}

	@ApplicationModuleListener
	void on(ItemMerged e) {
		jdbc.sql("UPDATE ledger_lots SET item_id = :target WHERE item_id = :source")
			.param("target", e.targetItemId())
			.param("source", e.itemId())
			.update();
	}

}
