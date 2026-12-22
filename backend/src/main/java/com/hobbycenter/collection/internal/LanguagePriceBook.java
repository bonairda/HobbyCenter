package com.hobbycenter.collection.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.collection.ItemPrices.LanguagePrice;
import com.hobbycenter.collection.ItemPrices.PriceOrigin;
import com.hobbycenter.collection.RecordPreferences;
import com.hobbycenter.collection.internal.ValuationService.Estimate;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.CatalogSet;
import com.hobbycenter.content.ItemCatalog.CatalogSetRef;
import com.hobbycenter.shared.pricing.ExchangeRates;

/**
 * Lo que vale una carta en cada idioma sin tener que apuntarlo (ADR-223): lo que ha apuntado la
 * persona; si no, lo que han apuntado otros en esa carta; si no, lo que suelen valer en ese idioma las
 * demás de su expansión o de su juego, frente al precio de la carta.
 */
@Component
class LanguagePriceBook {

	/** Cartas apuntadas que hacen falta para estimar las demás de la expansión o del juego. */
	static final int MIN_IN_SET = 3;

	static final int MIN_IN_GAME = 5;

	/** Lo que se sale de aquí es una errata (o alguien probando) y no cuenta para los demás. */
	private static final double LEAST = 0.05;

	private static final double MOST = 10;

	private static final int MAX_NOTES = 50_000;

	private static final Duration FRESH = Duration.ofMinutes(10);

	private final JdbcClient jdbc;

	private final ItemCatalog items;

	private final ExchangeRates rates;

	private final Clock clock;

	private volatile Usual usual;

	LanguagePriceBook(JdbcClient jdbc, ItemCatalog items, ExchangeRates rates, Clock clock) {
		this.jdbc = jdbc;
		this.items = items;
		this.rates = rates;
		this.clock = clock;
	}

	/** Un grupo de cartas (una expansión o un juego) en un idioma. */
	private record Group(UUID contentTypeId, String value, String language) {
	}

	/** Cuánto valen frente al precio de la carta, y en cuántas cartas se basa. */
	private record Ratio(double value, int cards) {
	}

	private record Usual(Instant at, Map<Group, Ratio> bySet, Map<Group, Ratio> byGame) {
	}

	/** Por idioma, como mucho uno de cada; {@code now}, lo que vale hoy cada carta. */
	List<LanguagePrice> prices(UUID userId, Collection<UUID> itemIds, Map<UUID, Estimate> now) {
		if (itemIds.isEmpty()) {
			return List.of();
		}
		Map<UUID, Map<String, LanguagePrice>> out = new HashMap<>();
		Map<UUID, Map<String, List<LanguagePrice>>> others = new HashMap<>();
		jdbc.sql("SELECT * FROM card_language_prices WHERE item_id IN (:ids) ORDER BY noted_on DESC, user_id")
			.param("ids", itemIds)
			.query((rs, n) -> {
				LanguagePrice p = noted(rs);
				if (userId.equals(rs.getObject("user_id", UUID.class))) {
					out.computeIfAbsent(p.itemId(), k -> new TreeMap<>()).put(p.language(), p);
				}
				else {
					others.computeIfAbsent(p.itemId(), k -> new HashMap<>())
						.computeIfAbsent(p.language(), k -> new ArrayList<>())
						.add(p);
				}
				return null;
			})
			.list();
		Function<String, Function<String, Double>> rate = memo();
		others.forEach((item, byLanguage) -> byLanguage.forEach((language, notes) -> {
			LanguagePrice shared = shared(notes, now.get(item), rate);
			if (shared != null) {
				out.computeIfAbsent(item, k -> new TreeMap<>()).putIfAbsent(language, shared);
			}
		}));
		estimate(itemIds, now, out);
		return out.values().stream().flatMap(m -> m.values().stream()).toList();
	}

	/** Hay un apunte nuevo o uno menos: lo que suelen valer se vuelve a calcular. */
	void changed() {
		usual = null;
	}

	private LanguagePrice shared(List<LanguagePrice> notes, Estimate now, Function<String, Function<String, Double>> rate) {
		List<Double> ratios = notes.stream().map(p -> ratio(p, rate)).filter(LanguagePriceBook::sane).toList();
		if (now != null && now.valueCents() > 0 && !ratios.isEmpty()) {
			return of(notes.getFirst(), now, median(ratios), PriceOrigin.SHARED, ratios.size());
		}
		// Sin precio de la carta con el que comparar, lo último que se apuntó
		return now != null ? null
				: notes.stream()
					.findFirst()
					.map(p -> new LanguagePrice(p.itemId(), p.language(), p.currency(), p.cents(), null, null, p.notedOn(),
							PriceOrigin.SHARED, 1))
					.orElse(null);
	}

	private void estimate(Collection<UUID> itemIds, Map<UUID, Estimate> now, Map<UUID, Map<String, LanguagePrice>> out) {
		Usual u = usual();
		if (u.bySet().isEmpty() && u.byGame().isEmpty()) {
			return;
		}
		Map<CatalogSetRef, String> games = new HashMap<>();
		items.catalogSetOf(itemIds).forEach((item, set) -> {
			Estimate e = now.get(item);
			if (e == null || e.valueCents() <= 0) {
				return;
			}
			String game = game(set, games);
			for (String language : RecordPreferences.CARD_LANGUAGES) {
				Ratio r = u.bySet().get(new Group(set.contentTypeId(), set.value(), language));
				if (r == null && game != null) {
					r = u.byGame().get(new Group(set.contentTypeId(), game, language));
				}
				if (r != null) {
					out.computeIfAbsent(item, k -> new TreeMap<>())
						.putIfAbsent(language, of(new LanguagePrice(item, language, e.currency(), 0, null, null, null,
								PriceOrigin.ESTIMATED, r.cards()), e, r.value(), PriceOrigin.ESTIMATED, r.cards()));
				}
			}
		});
	}

	private Usual usual() {
		Usual u = usual;
		Instant at = clock.instant();
		if (u != null && !u.at().plus(FRESH).isBefore(at)) {
			return u;
		}
		Function<String, Function<String, Double>> rate = memo();
		Map<UUID, Map<String, List<Double>>> byCard = new HashMap<>();
		jdbc.sql("SELECT * FROM card_language_prices WHERE market_cents IS NOT NULL ORDER BY noted_on DESC LIMIT :max")
			.param("max", MAX_NOTES)
			.query((rs, n) -> noted(rs))
			.list()
			.forEach(p -> {
				Double r = ratio(p, rate);
				if (sane(r)) {
					byCard.computeIfAbsent(p.itemId(), k -> new HashMap<>())
						.computeIfAbsent(p.language(), k -> new ArrayList<>())
						.add(r);
				}
			});
		Map<Group, List<Double>> sets = new HashMap<>();
		Map<Group, List<Double>> byGame = new HashMap<>();
		Map<CatalogSetRef, String> games = new HashMap<>();
		if (!byCard.isEmpty()) {
			items.catalogSetOf(byCard.keySet()).forEach((item, set) -> byCard.get(item).forEach((language, ratios) -> {
				// Una carta cuenta una vez, la apunten los que la apunten
				double r = median(ratios);
				sets.computeIfAbsent(new Group(set.contentTypeId(), set.value(), language), k -> new ArrayList<>()).add(r);
				String game = game(set, games);
				if (game != null) {
					byGame.computeIfAbsent(new Group(set.contentTypeId(), game, language), k -> new ArrayList<>()).add(r);
				}
			}));
		}
		u = new Usual(at, enough(sets, MIN_IN_SET), enough(byGame, MIN_IN_GAME));
		usual = u;
		return u;
	}

	private String game(CatalogSetRef set, Map<CatalogSetRef, String> known) {
		if (!known.containsKey(set)) {
			known.put(set, items.catalogSet(set.contentTypeId(), set.value()).map(CatalogSet::group).orElse(null));
		}
		return known.get(set);
	}

	private static Map<Group, Ratio> enough(Map<Group, List<Double>> ratios, int min) {
		return ratios.entrySet()
			.stream()
			.filter(e -> e.getValue().size() >= min)
			.collect(Collectors.toMap(Map.Entry::getKey, e -> new Ratio(median(e.getValue()), e.getValue().size())));
	}

	/** El precio de hoy de la carta por ese tanto; desde aquí se mueve con ella. */
	private static LanguagePrice of(LanguagePrice p, Estimate now, double ratio, PriceOrigin origin, int basedOn) {
		return new LanguagePrice(p.itemId(), p.language(), now.currency(), Math.max(1, Math.round(now.valueCents() * ratio)),
				now.valueCents(), now.currency(), p.notedOn(), origin, basedOn);
	}

	private static Double ratio(LanguagePrice p, Function<String, Function<String, Double>> rate) {
		if (p.marketCents() == null || p.marketCents() <= 0) {
			return null;
		}
		Double r = rate.apply(p.currency()).apply(p.marketCurrency());
		return r == null ? null : (Double) (p.cents() * r / p.marketCents());
	}

	private static boolean sane(Double ratio) {
		return ratio != null && ratio >= LEAST && ratio <= MOST;
	}

	private Function<String, Function<String, Double>> memo() {
		Map<String, Double> known = new HashMap<>();
		return from -> to -> {
			String key = from + to;
			if (!known.containsKey(key)) {
				known.put(key, rates.rate(from, to));
			}
			return known.get(key);
		};
	}

	private static double median(List<Double> values) {
		List<Double> v = values.stream().sorted(Comparator.naturalOrder()).toList();
		int n = v.size();
		return n % 2 == 1 ? v.get(n / 2) : (v.get(n / 2 - 1) + v.get(n / 2)) / 2;
	}

	private static LanguagePrice noted(ResultSet rs) throws SQLException {
		return new LanguagePrice(rs.getObject("item_id", UUID.class), rs.getString("language"), rs.getString("currency"),
				rs.getLong("cents"), rs.getObject("market_cents", Long.class), rs.getString("market_currency"),
				rs.getObject("noted_on", LocalDate.class), PriceOrigin.MINE, 1);
	}

}
