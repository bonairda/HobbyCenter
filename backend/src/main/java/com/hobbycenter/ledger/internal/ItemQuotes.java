package com.hobbycenter.ledger.internal;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.ItemPrices;
import com.hobbycenter.collection.ItemPrices.DayPrice;
import com.hobbycenter.collection.ItemPrices.LanguagePrice;
import com.hobbycenter.shared.pricing.ExchangeRates;

/** Lo que vale una cosa un día, en una moneda y, en las cartas, en un idioma (ADR-203, ADR-295). */
@Component
class ItemQuotes {

	/** {@code cents} en la moneda pedida; {@code market}, en la del mercado. */
	record Quote(Long cents, Long market, String marketCurrency, LocalDate day) {
	}

	/** Los precios de un día de verdad: sin los que solo se saben de después. */
	record DayQuotes(Map<UUID, Quote> quotes, Map<UUID, Map<String, Long>> languages, LocalDate day) {

		/** Lo de {@code quantity} unidades; null si no se sabe. */
		Long worth(UUID itemId, String language, int quantity) {
			Quote q = itemId == null ? null : quotes.get(itemId);
			if (q == null || q.day().isAfter(day)) {
				return null;
			}
			Long unit = languages.getOrDefault(itemId, Map.of()).getOrDefault(language == null ? "" : language, q.cents());
			return unit == null || unit <= 0 ? null : (Long) (unit * quantity);
		}

	}

	private final ItemPrices prices;

	private final CollectionInsights collection;

	private final ExchangeRates rates;

	private final Clock clock;

	ItemQuotes(ItemPrices prices, CollectionInsights collection, ExchangeRates rates, Clock clock) {
		this.prices = prices;
		this.collection = collection;
		this.rates = rates;
		this.clock = clock;
	}

	/** @param userId de quién son los precios por idioma; null, una tienda */
	DayQuotes on(UUID userId, Collection<UUID> ids, LocalDate day, String currency) {
		Map<UUID, Quote> quotes = quote(ids, day, currency);
		return new DayQuotes(quotes, userId == null || quotes.isEmpty() ? Map.of() : languages(userId, ids, quotes, currency),
				day);
	}

	/** El precio de ese día o, si aún no se apuntaba, el primero que se sabe. */
	Map<UUID, Quote> quote(Collection<UUID> ids, LocalDate day, String to) {
		if (ids.isEmpty()) {
			return Map.of();
		}
		LocalDate today = LocalDate.now(clock);
		Map<UUID, Quote> out = new HashMap<>();
		Map<String, Double> rate = new HashMap<>();
		if (day.isBefore(today)) {
			prices.days(ids).forEach((id, l) -> {
				DayPrice p = l.stream().filter(d -> !d.day().isAfter(day)).reduce((a, b) -> b).orElse(l.getFirst());
				out.put(id, quote(p.cents(), p.currency(), p.day().isAfter(day) ? p.day() : day, to, rate));
			});
		}
		List<UUID> rest = ids.stream().filter(id -> !out.containsKey(id)).toList();
		if (!rest.isEmpty()) {
			collection.values(rest).forEach((id, v) -> out.put(id, quote(v.unitCents(), v.currency(), today, to, rate)));
		}
		return out;
	}

	private Quote quote(long cents, String currency, LocalDate day, String to, Map<String, Double> rate) {
		Double r = rate.computeIfAbsent(currency, c -> rates.rate(c, to));
		return new Quote(r == null ? null : (Long) Math.round(cents * r), cents <= 0 ? null : (Long) cents, currency, day);
	}

	Map<UUID, Map<String, Long>> languages(UUID userId, Collection<UUID> ids, Map<UUID, Quote> quotes, String to) {
		Map<UUID, Map<String, Long>> out = new HashMap<>();
		for (LanguagePrice p : prices.languagePrices(userId, ids)) {
			Quote q = quotes.get(p.itemId());
			Long cents = rates.convert(p.follow(q == null ? null : q.market(), q == null ? null : q.marketCurrency()),
					p.currency(), to);
			if (cents != null) {
				out.computeIfAbsent(p.itemId(), k -> new TreeMap<>()).put(p.language(), cents);
			}
		}
		return out;
	}

}
