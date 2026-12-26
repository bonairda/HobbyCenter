package com.hobbycenter.collection.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionEvents.WishlistItemAvailable;
import com.hobbycenter.collection.PriceWatch;
import com.hobbycenter.collection.WishlistAlerts;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.shared.web.ApiException;

/**
 * Alertas de la lista de deseos (ADR-095): a quién avisar cuando un item aparece a la venta y los
 * ajustes de cada persona por item (avisar o no, precio máximo).
 */
@Service
@Transactional
public class WishlistAlertService implements WishlistAlerts, PriceWatch {

	/** Con un máximo, avisos encendidos y todavía en la lista de deseos. */
	private static final String WANTED = """
			s.enabled AND s.max_price_cents IS NOT NULL AND EXISTS (SELECT 1 FROM user_items u
			 WHERE u.user_id = s.user_id AND u.item_id = s.item_id AND u.in_wishlist AND u.deleted_at IS NULL)
			""";

	/** Como mucho un aviso al día por persona, item y tipo. */
	static final Duration DEDUP = Duration.ofDays(1);

	record Settings(boolean enabled, Integer maxPriceCents, String currency) {

		static final Settings DEFAULT = new Settings(true, null, "EUR");

	}

	/** El último precio apuntado no pasa del máximo, en la misma moneda. */
	private static final String BELOW = """
			(SELECT p.currency = s.currency AND p.price_cents <= s.max_price_cents FROM item_price_days p
			 WHERE p.item_id = s.item_id ORDER BY p.day DESC LIMIT 1)
			""";

	private final JdbcClient jdbc;

	private final ItemRefs refs;

	private final HobbyRules rules;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final org.springframework.beans.factory.ObjectProvider<SetService> sets;

	WishlistAlertService(JdbcClient jdbc, ItemRefs refs, HobbyRules rules, ApplicationEventPublisher events,
			Clock clock, org.springframework.beans.factory.ObjectProvider<SetService> sets) {
		this.sets = sets;
		this.jdbc = jdbc;
		this.refs = refs;
		this.rules = rules;
		this.events = events;
		this.clock = clock;
	}

	@Override
	public int itemAvailable(UUID itemId, Kind kind, Long priceCents, String currency, String where, String route,
			UUID excludeUserId) {
		ItemSummary item = refs.summaries(List.of(itemId)).get(itemId);
		if (item == null || !rules.moduleEnabled(item.hobbyId(), HobbyRules.WISHLIST)) {
			return 0;
		}
		record Watcher(UUID userId, boolean enabled, Integer max, String currency) {
		}
		List<Watcher> watchers = jdbc.sql("""
				SELECT u.user_id, coalesce(s.enabled, true) AS enabled, s.max_price_cents, coalesce(s.currency, 'EUR') AS currency
				FROM user_items u
				LEFT JOIN wishlist_alert_settings s ON s.user_id = u.user_id AND s.item_id = u.item_id
				WHERE u.item_id = :item AND u.in_wishlist AND u.deleted_at IS NULL
				""")
			.param("item", itemId)
			.query((rs, n) -> new Watcher(rs.getObject(1, UUID.class), rs.getBoolean(2),
					(Integer) rs.getObject(3), rs.getString(4)))
			.list();
		Instant now = clock.instant();
		String title = ItemRefs.title(item);
		int sent = 0;
		for (Watcher w : watchers) {
			if (!w.enabled() || w.userId().equals(excludeUserId) || (kind != Kind.RELEASED && !priceOk(w.max(), w.currency(), priceCents, currency))) {
				continue;
			}
			if (claim(w.userId(), itemId, kind, now)) {
				events.publishEvent(new WishlistItemAvailable(w.userId(), itemId, kind.name(), title, priceCents, currency,
						where, route));
				sent++;
			}
		}
		if (kind != Kind.RELEASED) {
			sent += setFollowers(itemId, kind, title, priceCents, currency, where, route, excludeUserId, now);
		}
		return sent;
	}

	/**
	 * Quien sigue con aviso un set al que le falta este item (ADR-116). Comparte el límite diario
	 * con la wishlist: si ya se le avisó hoy por la wishlist, no se repite.
	 */
	private int setFollowers(UUID itemId, Kind kind, String title, Long priceCents, String currency, String where,
			String route, UUID excludeUserId, Instant now) {
		SetService setService = sets.getObject();
		java.util.Set<String> keys = setService.keysOf(itemId);
		if (keys.isEmpty()) {
			return 0;
		}
		record Follower(UUID userId, String key) {
		}
		List<Follower> followers = jdbc.sql("""
				SELECT DISTINCT ON (f.user_id) f.user_id, f.set_key FROM set_follows f
				WHERE f.set_key IN (:keys) AND f.alert_on_sale
				  AND NOT EXISTS (SELECT 1 FROM user_items u WHERE u.user_id = f.user_id AND u.item_id = :item
				                  AND u.in_collection AND u.deleted_at IS NULL)
				ORDER BY f.user_id, f.goal DESC, f.set_key
				""")
			.param("keys", keys)
			.param("item", itemId)
			.query((rs, n) -> new Follower(rs.getObject(1, UUID.class), rs.getString(2)))
			.list();
		int sent = 0;
		for (Follower f : followers) {
			if (f.userId().equals(excludeUserId)) {
				continue;
			}
			java.util.Optional<String> setName = setService.name(f.key(), f.userId());
			if (setName.isPresent() && claim(f.userId(), itemId, kind, now)) {
				events.publishEvent(new com.hobbycenter.collection.CollectionEvents.SetItemAvailable(f.userId(), itemId,
						title, f.key(), setName.get(), priceCents, currency, where, route));
				sent++;
			}
		}
		return sent;
	}

	@Transactional(readOnly = true)
	Settings settings(UUID userId, UUID itemId) {
		return jdbc.sql("SELECT enabled, max_price_cents, currency FROM wishlist_alert_settings WHERE user_id = :u AND item_id = :i")
			.param("u", userId)
			.param("i", itemId)
			.query((rs, n) -> new Settings(rs.getBoolean(1), (Integer) rs.getObject(2), rs.getString(3)))
			.optional()
			.orElse(Settings.DEFAULT);
	}

	Settings save(UUID userId, UUID itemId, boolean enabled, Integer maxPriceCents, String currency) {
		if (maxPriceCents != null && (maxPriceCents <= 0 || maxPriceCents > 100_000_000)) {
			throw ApiException.badRequest("validation", "maxPriceCents: 1-100000000");
		}
		String cur = currency == null || currency.isBlank() ? "EUR" : currency.toUpperCase(java.util.Locale.ROOT);
		if (!cur.matches("[A-Z]{3}")) {
			throw ApiException.badRequest("validation", "currency: ISO 4217");
		}
		jdbc.sql("""
				INSERT INTO wishlist_alert_settings (user_id, item_id, enabled, max_price_cents, currency, updated_at)
				VALUES (:u, :i, :e, :m, :c, :now)
				ON CONFLICT (user_id, item_id) DO UPDATE SET enabled = :e, max_price_cents = :m, currency = :c, updated_at = :now,
				       market_alerted_at = NULL
				""")
			.param("u", userId)
			.param("i", itemId)
			.param("e", enabled)
			.param("m", maxPriceCents)
			.param("c", cur)
			.param("now", Timestamp.from(clock.instant()))
			.update();
		// Si ya vale menos, quien pone el máximo lo está viendo: se avisará cuando suba y vuelva a bajar
		jdbc.sql("UPDATE wishlist_alert_settings s SET market_alerted_at = :now WHERE user_id = :u AND item_id = :i AND " + BELOW)
			.param("u", userId)
			.param("i", itemId)
			.param("now", Timestamp.from(clock.instant()))
			.update();
		return new Settings(enabled, maxPriceCents, cur);
	}

	/** Lo que alguien quiere a un precio: hay que saber cada noche a cuánto está, aunque nadie lo tenga. */
	@Override
	@Transactional(readOnly = true)
	public java.util.Collection<UUID> watchedItems() {
		return jdbc.sql("SELECT DISTINCT s.item_id FROM wishlist_alert_settings s WHERE " + WANTED).query(UUID.class).list();
	}

	/**
	 * Tras apuntar los precios de la noche: avisa a quien quería algo por ese precio o menos, una vez al bajar
	 * del máximo; si sube y vuelve a bajar, otra (ADR-337).
	 * @return avisos enviados
	 */
	int marketPrices() {
		jdbc.sql("UPDATE wishlist_alert_settings s SET market_alerted_at = NULL WHERE market_alerted_at IS NOT NULL AND NOT coalesce(" + BELOW + ", true)")
			.update();
		record Reached(UUID userId, UUID itemId) {
		}
		Instant now = clock.instant();
		List<Reached> reached = jdbc.sql("UPDATE wishlist_alert_settings s SET market_alerted_at = :now WHERE market_alerted_at IS NULL AND "
				+ WANTED + " AND " + BELOW + " RETURNING user_id, item_id")
			.param("now", Timestamp.from(now))
			.query((rs, n) -> new Reached(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
			.list();
		Map<UUID, ItemSummary> items = refs.summaries(reached.stream().map(Reached::itemId).distinct().toList());
		int sent = 0;
		for (Reached r : reached) {
			ItemSummary item = items.get(r.itemId());
			if (item == null || !item.published() || !rules.moduleEnabled(item.hobbyId(), HobbyRules.WISHLIST)
					|| !claim(r.userId(), r.itemId(), Kind.MARKET_PRICE, now)) {
				continue;
			}
			record Price(long cents, String currency) {
			}
			Price price = jdbc.sql("SELECT price_cents, currency FROM item_price_days WHERE item_id = :i ORDER BY day DESC LIMIT 1")
				.param("i", r.itemId())
				.query((rs, n) -> new Price(rs.getLong(1), rs.getString(2)))
				.single();
			events.publishEvent(new WishlistItemAvailable(r.userId(), r.itemId(), Kind.MARKET_PRICE.name(),
					ItemRefs.title(item), price.cents(), price.currency(), null,
					"/h/" + refs.ref(item).hobby() + "/items/" + item.id()));
			sent++;
		}
		return sent;
	}

	/** Ajustes de alertas de la persona (descarga de datos). */
	@Transactional(readOnly = true)
	List<Map<String, Object>> export(UUID userId) {
		return jdbc.sql("SELECT item_id, enabled, max_price_cents, currency FROM wishlist_alert_settings WHERE user_id = :u")
			.param("u", userId)
			.query((rs, n) -> {
				Map<String, Object> m = new java.util.LinkedHashMap<>();
				m.put("itemId", rs.getObject(1, UUID.class).toString());
				m.put("enabled", rs.getBoolean(2));
				m.put("maxPriceCents", rs.getObject(3));
				m.put("currency", rs.getString(4));
				return m;
			})
			.list();
	}

	/** Sin máximo, siempre; con máximo, si hay precio en la misma moneda y no lo pasa. */
	static boolean priceOk(Integer max, String maxCurrency, Long price, String currency) {
		if (max == null) {
			return true;
		}
		return price != null && currency != null && currency.equalsIgnoreCase(maxCurrency) && price <= max;
	}

	/** Reserva el aviso de hoy para la persona, el item y el tipo (false si ya se le avisó). */
	boolean claim(UUID userId, UUID itemId, Kind kind, Instant now) {
		return jdbc.sql("""
				INSERT INTO wishlist_alerts_sent (user_id, item_id, kind, sent_at) VALUES (:u, :i, :k, :now)
				ON CONFLICT (user_id, item_id, kind) DO UPDATE SET sent_at = :now
				WHERE wishlist_alerts_sent.sent_at < :since
				""")
			.param("u", userId)
			.param("i", itemId)
			.param("k", kind.name())
			.param("now", Timestamp.from(now))
			.param("since", Timestamp.from(now.minus(DEDUP)))
			.update() > 0;
	}

}
