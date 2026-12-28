package com.hobbycenter.collection.internal;

import java.time.Clock;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.content.ContentEvents.ItemMerged;

/**
 * Al fusionar un item duplicado, las relaciones y entradas de listas pasan al item
 * canónico. Si el usuario ya tenía el canónico, se combinan.
 */
@Component
class ItemMergedListener {

	private final UserItemRepository userItems;

	private final JdbcClient jdbc;

	private final Clock clock;

	private final SetService sets;

	ItemMergedListener(UserItemRepository userItems, JdbcClient jdbc, Clock clock, SetService sets) {
		this.sets = sets;
		this.userItems = userItems;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@ApplicationModuleListener
	void on(ItemMerged e) {
		sets.itemMerged(e.itemId(), e.targetItemId());
		for (UserItem source : userItems.findByItem(e.itemId())) {
			userItems.find(source.getUserId(), e.targetItemId()).ifPresentOrElse(target -> {
				target.absorb(source);
				source.markDeleted(clock.instant());
			}, () -> source.moveTo(e.targetItemId()));
		}
		jdbc.sql("""
				INSERT INTO user_list_items (list_id, item_id, position, note, added_at, added_by)
				SELECT list_id, :target, position, note, added_at, added_by FROM user_list_items WHERE item_id = :source
				ON CONFLICT DO NOTHING
				""").param("target", e.targetItemId()).param("source", e.itemId()).update();
		jdbc.sql("DELETE FROM user_list_items WHERE item_id = :source").param("source", e.itemId()).update();
		jdbc.sql("""
				UPDATE card_language_prices p SET item_id = :target WHERE item_id = :source AND NOT EXISTS (
				  SELECT 1 FROM card_language_prices o
				  WHERE o.user_id = p.user_id AND o.language = p.language AND o.item_id = :target)
				""").param("target", e.targetItemId()).param("source", e.itemId()).update();
		jdbc.sql("DELETE FROM card_language_prices WHERE item_id = :source").param("source", e.itemId()).update();
		jdbc.sql("UPDATE item_copies SET item_id = :target WHERE item_id = :source")
			.param("target", e.targetItemId())
			.param("source", e.itemId())
			.update();
		jdbc.sql("""
				INSERT INTO deck_cards (deck_id, item_id, zone, quantity, added_at)
				SELECT deck_id, :target, zone, quantity, added_at FROM deck_cards WHERE item_id = :source
				ON CONFLICT (deck_id, item_id, zone) DO UPDATE SET quantity = least(99, deck_cards.quantity + excluded.quantity)
				""").param("target", e.targetItemId()).param("source", e.itemId()).update();
		jdbc.sql("DELETE FROM deck_cards WHERE item_id = :source").param("source", e.itemId()).update();
		jdbc.sql("""
				INSERT INTO recommendation_dismissals (user_id, item_id, created_at)
				SELECT user_id, :target, created_at FROM recommendation_dismissals WHERE item_id = :source
				ON CONFLICT DO NOTHING
				""").param("target", e.targetItemId()).param("source", e.itemId()).update();
		jdbc.sql("DELETE FROM recommendation_dismissals WHERE item_id = :source").param("source", e.itemId()).update();
		jdbc.sql("UPDATE card_scans SET item_id = :target WHERE item_id = :source")
			.param("target", e.targetItemId())
			.param("source", e.itemId())
			.update();
		jdbc.sql("UPDATE scan_session_cards SET item_id = :target WHERE item_id = :source")
			.param("target", e.targetItemId())
			.param("source", e.itemId())
			.update();
		jdbc.sql("UPDATE activity_logs SET item_id = :target WHERE item_id = :source")
			.param("target", e.targetItemId())
			.param("source", e.itemId())
			.update();
	}

}
