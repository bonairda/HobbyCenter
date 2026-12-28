package com.hobbycenter.collection.internal;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;

/**
 * Datos personales de Collection: exporta hobbies seguidos, colección, wishlist y
 * seguimiento (con el título de cada item) y listas con sus items. Al anonimizar una
 * cuenta se borran: no tienen sentido sin su dueño y pueden revelar gustos personales.
 */
@Component
class CollectionPersonalData implements PersonalDataContributor {

	private final JdbcClient jdbc;

	private final ItemRefs refs;

	private final LoanService loans;

	CollectionPersonalData(JdbcClient jdbc, ItemRefs refs, LoanService loans) {
		this.jdbc = jdbc;
		this.refs = refs;
		this.loans = loans;
	}

	@Override
	public String section() {
		return "collection";
	}

	@Override
	public Object export(UUID userId) {
		List<Map<String, Object>> items = jdbc.sql("""
				SELECT item_id, in_collection, in_wishlist, wishlist_priority, tracking_status, progress, quantity,
				       condition, acquired_at, purchase_price_cents, currency, personal_rating, notes, custom_attributes,
				       visibility, started_at, finished_at, location, languages, for_trade, for_sale, created_at, updated_at
				FROM user_items WHERE user_id = :u AND deleted_at IS NULL ORDER BY created_at
				""").param("u", userId).query().listOfRows();
		List<Map<String, Object>> lists = jdbc.sql("""
				SELECT id, hobby_id, name, description, visibility, is_ranked, is_set, created_at FROM user_lists
				WHERE user_id = :u AND deleted_at IS NULL ORDER BY created_at
				""").param("u", userId).query().listOfRows();
		List<Map<String, Object>> listItems = jdbc.sql("""
				SELECT li.list_id, li.item_id, li.position, li.note, li.added_at FROM user_list_items li
				JOIN user_lists l ON l.id = li.list_id WHERE l.user_id = :u AND l.deleted_at IS NULL ORDER BY li.list_id, li.position
				""").param("u", userId).query().listOfRows();
		Set<UUID> ids = new HashSet<>();
		items.forEach(r -> ids.add((UUID) r.get("item_id")));
		listItems.forEach(r -> ids.add((UUID) r.get("item_id")));
		Map<UUID, ItemSummary> titles = refs.summaries(ids);
		items.forEach(r -> r.put("title", title(titles, r.get("item_id"))));
		listItems.forEach(r -> r.put("title", title(titles, r.get("item_id"))));
		for (Map<String, Object> list : lists) {
			list.put("items", listItems.stream().filter(li -> li.get("list_id").equals(list.get("id"))).map(li -> {
				Map<String, Object> copy = new LinkedHashMap<>(li);
				copy.remove("list_id");
				return copy;
			}).toList());
		}
		for (Map<String, Object> list : lists) {
			list.put("sharedWithPeople", jdbc.sql("SELECT count(*) FROM user_list_shares WHERE list_id = :l")
				.param("l", list.get("id"))
				.query(Integer.class)
				.single());
		}
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("followedHobbies", jdbc.sql("SELECT hobby_id, followed_at FROM user_hobbies WHERE user_id = :u ORDER BY sort_order")
			.param("u", userId)
			.query()
			.listOfRows());
		data.put("items", items);
		data.put("lists", lists);
		data.put("listsSharedWithMe", jdbc.sql("""
				SELECT s.list_id, l.name, s.can_edit, s.created_at FROM user_list_shares s
				JOIN user_lists l ON l.id = s.list_id WHERE s.user_id = :u AND l.deleted_at IS NULL ORDER BY s.created_at
				""").param("u", userId).query().listOfRows());
		data.put("savedLists", jdbc.sql("""
				SELECT s.list_id, l.name, s.created_at FROM user_list_saves s
				JOIN user_lists l ON l.id = s.list_id WHERE s.user_id = :u AND l.deleted_at IS NULL ORDER BY s.created_at
				""").param("u", userId).query().listOfRows());
		data.put("donations", jdbc.sql("""
				SELECT d.id, d.list_id, d.item_id, d.status, d.donor_id = :u AS given, d.still_has, d.created_at, d.resolved_at
				FROM list_donations d WHERE d.donor_id = :u OR d.recipient_id = :u ORDER BY d.created_at
				""").param("u", userId).query().listOfRows());
		data.put("journal", jdbc.sql("""
				SELECT item_id, kind, day, duration_minutes, players, notes, visibility, created_at FROM activity_logs
				WHERE user_id = :u ORDER BY day
				""").param("u", userId).query().listOfRows());
		data.put("copies", jdbc.sql("""
				SELECT item_id, company, grade, certificate, value_cents, currency, location, notes, photo_file_ids, created_at
				FROM item_copies WHERE user_id = :u ORDER BY created_at
				""").param("u", userId).query().listOfRows());
		data.put("decks", jdbc.sql("""
				SELECT d.name, d.section, d.notes, d.created_at, c.item_id, c.zone, c.quantity
				FROM decks d LEFT JOIN deck_cards c ON c.deck_id = d.id WHERE d.user_id = :u ORDER BY d.created_at, c.zone, c.added_at
				""").param("u", userId).query().listOfRows());
		data.put("loans", loans.export(userId));
		data.put("wishlistAlerts", jdbc.sql("SELECT item_id, enabled, max_price_cents, currency FROM wishlist_alert_settings WHERE user_id = :u")
			.param("u", userId)
			.query()
			.listOfRows());
		data.put("releaseReminders", jdbc.sql("SELECT item_id, created_at FROM release_reminders WHERE user_id = :u")
			.param("u", userId)
			.query()
			.listOfRows());
		data.put("calendar", jdbc.sql("""
				SELECT hobby_id, section, day, at_time, title, notes, remind_before, created_at FROM calendar_notes
				WHERE user_id = :u ORDER BY day
				""").param("u", userId).query().listOfRows());
		data.put("calendarLink", jdbc.sql("SELECT created_at, read_at FROM calendar_feeds WHERE user_id = :u")
			.param("u", userId)
			.query()
			.listOfRows());
		data.put("collectionValue", jdbc.sql("""
				SELECT day, currency, value_cents, items FROM collection_value_snapshots WHERE user_id = :u ORDER BY day
				""").param("u", userId).query().listOfRows());
		data.put("languagePrices", jdbc.sql("""
				SELECT item_id, language, currency, cents, noted_on FROM card_language_prices WHERE user_id = :u ORDER BY noted_on
				""").param("u", userId).query().listOfRows());
		data.put("cardScans", jdbc.sql("""
				SELECT item_id, language, condition, sure, read_text, created_at FROM card_scans WHERE user_id = :u ORDER BY created_at
				""").param("u", userId).query().listOfRows());
		data.put("scanSessions", jdbc.sql("""
				SELECT s.name, s.opening, s.cost_cents, s.started_at, c.pack, c.item_id, c.language, c.value_cents, c.created_at
				FROM scan_sessions s LEFT JOIN scan_session_cards c ON c.session_id = s.id
				WHERE s.user_id = :u ORDER BY s.started_at, c.created_at
				""").param("u", userId).query().listOfRows());
		data.put("recordPreferences", jdbc.sql("""
				SELECT currency, card_language, update_collection, trades_in_accounts, split_by, keep_wished
				FROM record_preferences WHERE user_id = :u
				""").param("u", userId).query().listOfRows());
		data.put("importAnswers", jdbc.sql("SELECT content_type_id, answered_at FROM import_answers WHERE user_id = :u")
			.param("u", userId)
			.query()
			.listOfRows());
		data.put("dismissedRecommendations", jdbc
			.sql("SELECT item_id, created_at FROM recommendation_dismissals WHERE user_id = :u ORDER BY created_at")
			.param("u", userId)
			.query()
			.listOfRows());
		data.put("sets", jdbc.sql("""
				SELECT set_key, hobby_id, goal, goal_due, alert_on_sale, completed_at, created_at FROM set_follows
				WHERE user_id = :u ORDER BY created_at
				""")
			.param("u", userId)
			.query()
			.listOfRows());
		return data;
	}

	private static String title(Map<UUID, ItemSummary> titles, Object id) {
		ItemSummary s = titles.get((UUID) id);
		return s == null ? null : s.title();
	}

	@ApplicationModuleListener
	void on(UserAnonymized e) {
		UUID u = e.userId();
		jdbc.sql("DELETE FROM collection_value_snapshots WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM collection_value_by_hobby WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM card_language_prices WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM card_scans WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM scan_sessions WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM record_preferences WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM recommendation_dismissals WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM import_answers WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM set_follows WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM item_copies WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM decks WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM calendar_feeds WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM calendar_notes WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM release_reminders WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM user_list_shares WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM user_list_saves WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM list_donations WHERE donor_id = :u OR recipient_id = :u").param("u", u).update();
		jdbc.sql("UPDATE user_list_items SET added_by = NULL WHERE added_by = :u").param("u", u).update();
		jdbc.sql("DELETE FROM user_lists WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM user_items WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM user_hobbies WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM activity_logs WHERE user_id = :u").param("u", u).update();
		loans.anonymize(u);
	}

}
