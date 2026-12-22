package com.hobbycenter.collection.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.ItemPrices;
import com.hobbycenter.collection.RecordPreferences;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.shared.pricing.ExchangeRates;
import com.hobbycenter.shared.web.ApiException;

/** Precios por idioma (ADR-205), su evolución y las preferencias al apuntar (ADR-206). */
@Service
@Transactional
class ItemPricesService implements ItemPrices, RecordPreferences {

	/** Tope de precios por idioma de una persona. */
	static final int MAX_NOTED = 20_000;

	private final JdbcClient jdbc;

	private final ValuationService valuation;

	private final ItemCatalog items;

	private final HobbyRules rules;

	private final Clock clock;

	ItemPricesService(JdbcClient jdbc, ValuationService valuation, ItemCatalog items, HobbyRules rules, Clock clock) {
		this.jdbc = jdbc;
		this.valuation = valuation;
		this.items = items;
		this.rules = rules;
		this.clock = clock;
	}

	@Override
	@Transactional(readOnly = true)
	public Map<UUID, List<DayPrice>> days(Collection<UUID> itemIds) {
		Map<UUID, List<DayPrice>> out = new HashMap<>();
		valuation.priceDays(itemIds)
			.forEach((id, l) -> out.put(id, l.stream().map(p -> new DayPrice(p.day(), p.currency(), p.cents())).toList()));
		return out;
	}

	@Override
	public void record(Collection<UUID> itemIds) {
		valuation.recordPrices(itemIds);
	}

	// --- Por idioma ------------------------------------------------------------------------------

	@Override
	@Transactional(readOnly = true)
	public List<LanguagePrice> languagePrices(UUID userId, Collection<UUID> itemIds) {
		return itemIds.isEmpty() ? List.of()
				: jdbc.sql("SELECT * FROM card_language_prices WHERE user_id = :u AND item_id IN (:ids) ORDER BY language")
					.param("u", userId)
					.param("ids", itemIds)
					.query(ItemPricesService::noted)
					.list();
	}

	/** @param cents null o 0 = se borra */
	void note(UUID userId, UUID itemId, String language, Long cents, String currency) {
		String lang = language.toUpperCase(Locale.ROOT);
		ItemSummary item = items.find(itemId).filter(ItemSummary::published).orElseThrow(() -> ApiException.notFound("Item"));
		if (!CARD_LANGUAGES.contains(lang)
				|| rules.contentType(item.contentTypeId()).filter(t -> t.setGrouping() != null).isEmpty()) {
			throw ApiException.badRequest("validation", "language: cards only, one of " + CARD_LANGUAGES);
		}
		if (cents == null || cents == 0) {
			jdbc.sql("DELETE FROM card_language_prices WHERE user_id = :u AND item_id = :i AND language = :l")
				.param("u", userId)
				.param("i", itemId)
				.param("l", lang)
				.update();
			return;
		}
		if (jdbc.sql("SELECT count(*) FROM card_language_prices WHERE user_id = :u").param("u", userId).query(Long.class).single() >= MAX_NOTED) {
			throw ApiException.unprocessable("limit-reached", "Too many prices");
		}
		String cur = currency == null || currency.isBlank() ? of(userId).currency() : currency(currency);
		ValuationService.Estimate now = estimate(itemId);
		jdbc.sql("""
				INSERT INTO card_language_prices (user_id, item_id, language, currency, cents, market_cents, market_currency, noted_on)
				VALUES (:u, :i, :l, :c, :p, :m, :mc, :d)
				ON CONFLICT (user_id, item_id, language)
				DO UPDATE SET currency = :c, cents = :p, market_cents = :m, market_currency = :mc, noted_on = :d
				""")
			.param("u", userId)
			.param("i", itemId)
			.param("l", lang)
			.param("c", cur)
			.param("p", cents)
			.param("m", now == null || now.valueCents() <= 0 ? null : now.valueCents(), Types.BIGINT)
			.param("mc", now == null || now.valueCents() <= 0 ? null : now.currency(), Types.VARCHAR)
			.param("d", LocalDate.now(clock))
			.update();
	}

	ValuationService.Estimate estimate(UUID itemId) {
		Map<UUID, UUID> one = new HashMap<>();
		one.put(itemId, null);
		return valuation.estimates(one).get(itemId);
	}

	static LanguagePrice noted(ResultSet rs, int n) throws SQLException {
		return new LanguagePrice(rs.getObject("item_id", UUID.class), rs.getString("language"), rs.getString("currency"),
				rs.getLong("cents"), rs.getObject("market_cents", Long.class), rs.getString("market_currency"),
				rs.getObject("noted_on", LocalDate.class));
	}

	// --- Preferencias ----------------------------------------------------------------------------

	@Override
	@Transactional(readOnly = true)
	public Preferences of(UUID userId) {
		return jdbc.sql("""
				SELECT currency, card_language, update_collection, trades_in_accounts, split_by
				FROM record_preferences WHERE user_id = :u
				""").param("u", userId).query(Preferences.class).optional().orElse(Preferences.DEFAULT);
	}

	Preferences save(UUID userId, Preferences p) {
		String lang = p.cardLanguage() == null || p.cardLanguage().isBlank() ? null : p.cardLanguage().toUpperCase(Locale.ROOT);
		if (lang != null && !CARD_LANGUAGES.contains(lang)) {
			throw ApiException.badRequest("validation", "cardLanguage: one of " + CARD_LANGUAGES);
		}
		if (!List.of("VALUE", "EQUAL").contains(p.splitBy())) {
			throw ApiException.badRequest("validation", "splitBy: VALUE or EQUAL");
		}
		jdbc.sql("""
				INSERT INTO record_preferences (user_id, currency, card_language, update_collection, trades_in_accounts, split_by)
				VALUES (:u, :c, :l, :uc, :ta, :s)
				ON CONFLICT (user_id) DO UPDATE SET currency = :c, card_language = :l, update_collection = :uc,
				  trades_in_accounts = :ta, split_by = :s
				""")
			.param("u", userId)
			.param("c", currency(p.currency()))
			.param("l", lang, Types.VARCHAR)
			.param("uc", p.updateCollection())
			.param("ta", p.tradesInAccounts())
			.param("s", p.splitBy())
			.update();
		return of(userId);
	}

	private static String currency(String code) {
		String c = code == null ? "" : code.strip().toUpperCase(Locale.ROOT);
		if (!ExchangeRates.CURRENCIES.contains(c)) {
			throw ApiException.badRequest("validation", "currency: one of " + ExchangeRates.CURRENCIES);
		}
		return c;
	}

}
