package com.hobbycenter.ledger.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.CollectionInsights.Holding;
import com.hobbycenter.collection.CollectionInsights.ItemValue;
import com.hobbycenter.collection.CollectionInsights.Owned;
import com.hobbycenter.collection.CollectionInsights.Purchase;
import com.hobbycenter.collection.CollectionTransfers;
import com.hobbycenter.collection.ItemPrices;
import com.hobbycenter.collection.RecordPreferences;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.content.ItemCatalog.SimilarItem;
import com.hobbycenter.content.ItemCatalog.Wanted;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.ledger.LedgerBooks;
import com.hobbycenter.ledger.internal.ItemQuotes.DayQuotes;
import com.hobbycenter.ledger.internal.LedgerController.LedgerImportPreview;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.HobbyCount;
import com.hobbycenter.shared.web.PageResponse;

/** Lotes comprados y vendidos, y sus cuentas (ADR-197). */
@Service
@Transactional
class LedgerService implements LedgerBooks {

	/** Tope de lotes por cuaderno. */
	static final int MAX_LOTS = 50_000;

	private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

	private static final int MOVES = 24;

	record Lot(UUID id, UUID itemId, UUID hobbyId, String title, int quantity, String currency, Long buyCents,
			LocalDate boughtOn, Long sellCents, long costsCents, LocalDate soldOn, String note, String source,
			UUID purchaseId, String language, Long buyValue, Long sellValue) {

		Long profit() {
			return sellCents == null || buyCents == null ? null : sellCents - costsCents - buyCents;
		}

	}

	private static final String COLUMNS = "id, item_id, hobby_id, title, quantity, currency, buy_cents, bought_on, "
			+ "sell_cents, costs_cents, sold_on, note, source, purchase_id, language, buy_value_cents, sell_value_cents";

	private final JdbcClient jdbc;

	private final ItemCatalog items;

	private final HobbyCatalog hobbies;

	private final CollectionInsights collection;

	private final CollectionTransfers transfers;

	private final Clock clock;

	private final RecordPreferences preferences;

	private final ItemQuotes quotes;

	private final ItemPrices prices;

	LedgerService(JdbcClient jdbc, ItemCatalog items, HobbyCatalog hobbies, CollectionInsights collection,
			CollectionTransfers transfers, Clock clock, RecordPreferences preferences, ItemQuotes quotes,
			ItemPrices prices) {
		this.prices = prices;
		this.quotes = quotes;
		this.preferences = preferences;
		this.jdbc = jdbc;
		this.items = items;
		this.hobbies = hobbies;
		this.collection = collection;
		this.transfers = transfers;
		this.clock = clock;
	}

	// --- Leer ------------------------------------------------------------------------------------

	@Override
	@Transactional(readOnly = true)
	public PageResponse<LedgerLotView> lots(Owner owner, Query q) {
		int size = Math.clamp(q.size(), 1, 100);
		int page = Math.max(0, q.page());
		Filter f = new Filter(owner);
		if (q.sold() != null) {
			f.and(q.sold() ? "sold_on IS NOT NULL" : "sold_on IS NULL");
		}
		f.hobby(q.hobby());
		if (q.q() != null && !q.q().isBlank()) {
			f.and("title ILIKE :q", "q", "%" + q.q().strip().replaceAll("([\\\\%_])", "\\\\$1") + "%");
		}
		if (q.year() != null) {
			f.and("(sold_on BETWEEN :from AND :to OR (sold_on IS NULL AND bought_on BETWEEN :from AND :to))");
			f.params.put("from", LocalDate.of(q.year(), 1, 1));
			f.params.put("to", LocalDate.of(q.year(), 12, 31));
		}
		if (q.purchase() != null) {
			f.and("purchase_id = :purchase", "purchase", q.purchase());
		}
		if (q.unlinked()) {
			f.and("item_id IS NULL");
		}
		long total = f.query("SELECT count(*)", "").query(Long.class).single();
		List<Lot> lots = f.query("SELECT " + COLUMNS,
				"ORDER BY coalesce(sold_on, bought_on) DESC NULLS LAST, created_at DESC, id LIMIT " + size + " OFFSET "
						+ (long) page * size)
			.query(LedgerService::lot)
			.list();
		return new PageResponse<>(views(lots, matches(lots)), page, size, total, (int) Math.ceilDiv(total, size));
	}

	@Override
	@Transactional(readOnly = true)
	public LedgerStatsView stats(Owner owner, String hobby, Integer year, String currency) {
		LocalDate today = LocalDate.now(clock);
		Filter all = new Filter(owner);
		all.hobby(hobby);
		List<String> currencies = currencies(all);
		String main = main(currencies, currency);
		all.and("currency = :currency", "currency", main);
		List<Integer> years = all.query(
				"SELECT DISTINCT y FROM (SELECT unnest(ARRAY[extract(year FROM bought_on), extract(year FROM sold_on)])::int AS y",
				") t WHERE y IS NOT NULL ORDER BY y DESC")
			.query(Integer.class)
			.list();
		LocalDate from = year == null ? LocalDate.of(1900, 1, 1) : LocalDate.of(year, 1, 1);
		LocalDate to = year == null ? LocalDate.of(9999, 12, 31) : LocalDate.of(year, 12, 31);

		record Totals(long spent, long income, long profit, long cost, int units, int won, int lost, int unknown, long soldPriced,
				long soldValue, long boughtPriced, long boughtValue, int unlinked) {
		}
		Totals t = all.query("""
				SELECT coalesce(sum(buy_cents) FILTER (WHERE bought_on BETWEEN :from AND :to), 0)::bigint AS spent,
				       coalesce(sum(sell_cents - costs_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS income,
				       coalesce(sum(sell_cents - costs_cents - buy_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS profit,
				       coalesce(sum(buy_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS cost,
				       coalesce(sum(quantity) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::int AS units,
				       (count(*) FILTER (WHERE sold_on BETWEEN :from AND :to AND sell_cents - costs_cents > buy_cents))::int AS won,
				       (count(*) FILTER (WHERE sold_on BETWEEN :from AND :to AND sell_cents - costs_cents < buy_cents))::int AS lost,
				       (count(*) FILTER (WHERE sold_on BETWEEN :from AND :to AND buy_cents IS NULL))::int AS unknown,
				       coalesce(sum(sell_cents) FILTER (WHERE sold_on BETWEEN :from AND :to AND sell_value_cents > 0), 0)::bigint AS sold_priced,
				       coalesce(sum(sell_value_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS sold_value,
				       coalesce(sum(buy_cents) FILTER (WHERE bought_on BETWEEN :from AND :to AND buy_value_cents > 0), 0)::bigint AS bought_priced,
				       coalesce(sum(buy_value_cents) FILTER (WHERE bought_on BETWEEN :from AND :to), 0)::bigint AS bought_value,
				       (count(*) FILTER (WHERE item_id IS NULL))::int AS unlinked
				""", "")
			.param("from", from)
			.param("to", to)
			.query(Totals.class)
			.single();

		LocalDate first = year == null ? today.withDayOfMonth(1).minusMonths(11) : from;
		Map<LocalDate, long[]> byMonth = new HashMap<>();
		all.query("""
				SELECT m, sum(spent)::bigint, sum(income)::bigint, sum(profit)::bigint FROM (
				  SELECT date_trunc('month', d.day)::date AS m, d.spent, d.income, d.profit
				  FROM (SELECT *""", """
				  ) l CROSS JOIN LATERAL (VALUES
				    (l.bought_on, coalesce(l.buy_cents, 0), 0::bigint, 0::bigint),
				    (l.sold_on, 0::bigint, l.sell_cents - l.costs_cents, coalesce(l.sell_cents - l.costs_cents - l.buy_cents, 0))
				  ) d (day, spent, income, profit) WHERE d.day >= :first AND d.day < :end
				) x GROUP BY m""")
			.param("first", first)
			.param("end", first.plusMonths(12))
			.query((rs, n) -> byMonth.put(rs.getObject(1, LocalDate.class),
					new long[] { rs.getLong(2), rs.getLong(3), rs.getLong(4) }))
			.list();
		List<LedgerMonthView> months = new ArrayList<>();
		for (LocalDate m = first; m.isBefore(first.plusMonths(12)); m = m.plusMonths(1)) {
			long[] v = byMonth.getOrDefault(m, new long[3]);
			months.add(new LedgerMonthView(m, v[0], v[1], v[2]));
		}

		List<Lot> open = all.query("SELECT " + COLUMNS, "AND sold_on IS NULL").query(LedgerService::lot).list();
		Map<UUID, ItemValue> values = values(open);
		long openValue = 0;
		long openValuedCost = 0;
		Map<UUID, Long> moved = new HashMap<>();
		for (Lot l : open) {
			Long value = valueOf(l, values);
			if (value != null && l.buyCents() != null) {
				openValue += value;
				openValuedCost += l.buyCents();
				moved.put(l.id(), Math.abs(value - l.buyCents()));
			}
		}
		List<Lot> openMoves = open.stream()
			.filter(l -> moved.getOrDefault(l.id(), 0L) > 0)
			.sorted(Comparator.comparing((Lot l) -> moved.get(l.id())).reversed().thenComparing(Lot::id))
			.limit(MOVES)
			.toList();
		return new LedgerStatsView(main, currencies, years, t.spent(), t.income(), t.profit(), t.cost(), t.units(), t.won(),
				t.lost(), t.unknown(), open.stream().mapToInt(Lot::quantity).sum(),
				open.stream().map(Lot::buyCents).filter(Objects::nonNull).mapToLong(Long::longValue).sum(), openValue,
				openValuedCost, months, views(openMoves), soldMoves(all, from, to),
				t.soldPriced(), t.soldValue(), t.boughtPriced(), t.boughtValue(), t.unlinked());
	}

	@Override
	@Transactional(readOnly = true)
	public LedgerReportView report(Owner owner, LocalDate from, LocalDate to, String hobby, String currency) {
		LocalDate first = from == null ? LocalDate.now(clock) : from;
		LocalDate last = to == null ? first : to;
		if (last.isBefore(first)) {
			throw ApiException.badRequest("ledger-date-order", "to: before from");
		}
		Filter f = new Filter(owner);
		f.hobby(hobby);
		String main = currency != null && CURRENCY.matcher(currency).matches() ? currency
				: f.query("SELECT currency", "GROUP BY currency ORDER BY count(*) DESC, currency LIMIT 1")
					.query(String.class)
					.optional()
					.orElse("EUR");
		f.and("currency = :currency", "currency", main);
		f.params.put("from", first);
		f.params.put("to", last);
		record Totals(long bought, int boughtUnits, long sold, int soldUnits, long costs, long profit, long soldPriced,
				long soldValue, long boughtPriced, long boughtValue) {
		}
		Totals t = f.query("""
				SELECT coalesce(sum(buy_cents) FILTER (WHERE bought_on BETWEEN :from AND :to), 0)::bigint AS bought,
				       coalesce(sum(quantity) FILTER (WHERE bought_on BETWEEN :from AND :to), 0)::int AS bought_units,
				       coalesce(sum(sell_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS sold,
				       coalesce(sum(quantity) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::int AS sold_units,
				       coalesce(sum(costs_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS costs,
				       coalesce(sum(sell_cents - costs_cents - buy_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS profit,
				       coalesce(sum(sell_cents) FILTER (WHERE sold_on BETWEEN :from AND :to AND sell_value_cents > 0), 0)::bigint AS sold_priced,
				       coalesce(sum(sell_value_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS sold_value,
				       coalesce(sum(buy_cents) FILTER (WHERE bought_on BETWEEN :from AND :to AND buy_value_cents > 0), 0)::bigint AS bought_priced,
				       coalesce(sum(buy_value_cents) FILTER (WHERE bought_on BETWEEN :from AND :to), 0)::bigint AS bought_value
				""", "").query(Totals.class).single();
		List<LedgerMoveView> moves = f.query("""
				SELECT m.kind, m.day, l.title, l.quantity, m.cents, m.costs, m.profit, m.value FROM (SELECT *""", """
				) l CROSS JOIN LATERAL (VALUES
				  ('BUY', l.bought_on, l.buy_cents, 0::bigint, NULL::bigint, l.buy_value_cents),
				  ('SELL', l.sold_on, l.sell_cents, l.costs_cents, l.sell_cents - l.costs_cents - l.buy_cents, l.sell_value_cents)
				) m (kind, day, cents, costs, profit, value)
				WHERE m.day BETWEEN :from AND :to ORDER BY m.day DESC, l.created_at DESC, l.id, m.kind LIMIT 1000""")
			.query((rs, n) -> new LedgerMoveView(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getString(3),
					rs.getInt(4), rs.getObject(5, Long.class), rs.getLong(6), rs.getObject(7, Long.class), rs.getObject(8, Long.class)))
			.list();
		return new LedgerReportView(first, last, main, t.bought(), t.boughtUnits(), t.sold(), t.soldUnits(), t.costs(),
				t.profit(), t.sold() - t.costs() - t.bought(), moves, t.soldPriced(), t.soldValue(),
				t.boughtPriced(), t.boughtValue());
	}

	/** Las monedas de esos apuntes, la más usada primero. */
	private static List<String> currencies(Filter all) {
		return all.query("SELECT currency", "GROUP BY currency ORDER BY count(*) DESC, currency").query(String.class).list();
	}

	private static String main(List<String> currencies, String wanted) {
		return wanted != null && currencies.contains(wanted) ? wanted : currencies.isEmpty() ? "EUR" : currencies.getFirst();
	}

	@Override
	@Transactional(readOnly = true)
	public List<LedgerWorthPointView> worth(Owner owner, String hobby, String currency) {
		LocalDate today = LocalDate.now(clock);
		LocalDate yearAgo = today.minusYears(1);
		Filter f = new Filter(owner);
		f.hobby(hobby);
		f.and("currency = :currency", "currency", main(currencies(f), currency));
		f.and("(sold_on IS NULL OR sold_on > :since)", "since", yearAgo);
		List<Lot> lots = f.query("SELECT " + COLUMNS, "AND item_id IS NOT NULL AND buy_cents IS NOT NULL AND bought_on IS NOT NULL")
			.query(LedgerService::lot)
			.list();
		Map<UUID, ItemValue> now = values(lots);
		Map<UUID, NavigableMap<LocalDate, Long>> days = new HashMap<>();
		prices.days(lots.stream().map(Lot::itemId).collect(Collectors.toSet())).forEach((id, l) -> l.forEach(p -> {
			if (p.currency().equals(f.params.get("currency"))) {
				days.computeIfAbsent(id, k -> new TreeMap<>()).put(p.day(), p.cents());
			}
		}));
		// Lo mismo que cuenta el total de hoy: lo que tiene precio en esa moneda
		List<Lot> priced = lots.stream()
			.filter(l -> l.soldOn() == null ? valueOf(l, now) != null : days.containsKey(l.itemId()))
			.toList();
		Optional<LocalDate> first = priced.stream().map(l -> days.get(l.itemId())).filter(Objects::nonNull)
			.map(NavigableMap::firstKey).min(Comparator.naturalOrder());
		Optional<LocalDate> bought = priced.stream().map(Lot::boughtOn).min(Comparator.naturalOrder());
		if (first.isEmpty()) {
			return List.of();
		}
		LocalDate start = Stream.of(yearAgo, first.get(), bought.get()).max(Comparator.naturalOrder()).get();
		TreeSet<LocalDate> when = new TreeSet<>();
		Stream.of(days.values().stream().flatMap(d -> d.keySet().stream()), priced.stream().map(Lot::boughtOn),
				priced.stream().map(Lot::soldOn).filter(Objects::nonNull))
			.flatMap(Function.identity())
			.filter(d -> d.isAfter(start) && d.isBefore(today))
			.forEach(when::add);
		List<LocalDate> picked = LedgerTradeService.sample(new ArrayList<>(when));
		picked.addFirst(start);
		if (today.isAfter(start)) {
			picked.add(today);
		}
		return picked.stream().map(d -> {
			long paid = 0;
			long value = 0;
			for (Lot l : priced) {
				if (l.boughtOn().isAfter(d) || l.soldOn() != null && !l.soldOn().isAfter(d)) {
					continue;
				}
				paid += l.buyCents();
				value += d.equals(today) && l.soldOn() == null ? valueOf(l, now) : worthOn(l, d, days.get(l.itemId()), now);
			}
			return new LedgerWorthPointView(d, paid, value);
		}).toList();
	}

	/** Lo que valía ese día: el último precio apuntado; antes del primero, lo que valía al comprarlo o ese primero. */
	private static long worthOn(Lot l, LocalDate day, NavigableMap<LocalDate, Long> days, Map<UUID, ItemValue> now) {
		if (days == null) {
			return valueOf(l, now);
		}
		Map.Entry<LocalDate, Long> last = days.floorEntry(day);
		if (last == null && l.buyValue() != null) {
			return l.buyValue();
		}
		return (last == null ? days.firstEntry() : last).getValue() * l.quantity();
	}

	private List<LedgerLotView> soldMoves(Filter all, LocalDate from, LocalDate to) {
		return views(all.query("SELECT " + COLUMNS, "AND sold_on BETWEEN :from AND :to AND sell_cents - costs_cents <> buy_cents "
				+ "ORDER BY abs(sell_cents - costs_cents - buy_cents) DESC, id LIMIT " + MOVES)
			.param("from", from)
			.param("to", to)
			.query(LedgerService::lot)
			.list());
	}

	@Override
	@Transactional(readOnly = true)
	public List<HobbyCount> hobbies(Owner owner, boolean trades) {
		String mine = (owner.userId() != null ? "user_id" : "shop_id") + " = :owner";
		List<HobbyCount> counts = HobbyCount.of(jdbc.sql(trades ? """
				SELECT hobby_id, count(*) AS n FROM (
				  SELECT DISTINCT t.id, l.hobby_id FROM ledger_trades t LEFT JOIN ledger_trade_lines l
				    ON l.trade_id = t.id AND l.hobby_id IS NOT NULL
				  WHERE t.""" + mine + ") x GROUP BY hobby_id" : "SELECT hobby_id, count(*) AS n FROM ledger_lots WHERE " + mine
						+ " GROUP BY hobby_id")
			.param("owner", owner.userId() != null ? owner.userId() : owner.shopId())
			.query((rs, i) -> (Map.Entry<UUID, Long>) new AbstractMap.SimpleEntry<>(rs.getObject(1, UUID.class), rs.getLong(2)))
			.list(), slugs());
		if (owner.userId() == null) {
			return counts;
		}
		// Sin nada apuntado, se empieza por el hobby del que más se tiene: es lo que se vende
		Map<UUID, String> slugs = slugs();
		return Stream.concat(counts.stream(),
				collection.ownedHobbies(owner.userId())
					.stream()
					.map(slugs::get)
					.filter(h -> h != null && counts.stream().noneMatch(c -> h.equals(c.hobby())))
					.map(h -> new HobbyCount(h, 0)))
			.toList();
	}

	// --- Apuntar ---------------------------------------------------------------------------------

	@Override
	public LedgerLotView add(Owner owner, LedgerLotRequest r) {
		if (count(owner) >= MAX_LOTS) {
			throw ApiException.unprocessable("limit-reached", "Too many entries");
		}
		Lot lot = fromRequest(owner, Ids.newId(), r, null);
		Lot saved = lot;
		if (lot.soldOn() != null && lot.itemId() != null && lot.buyCents() == null) {
			// Sin decir lo que costó: de lo que ya está apuntado o de la colección, sin contarlo dos veces (ADR-295)
			saved = sale(owner, lot.itemId(), lot.hobbyId(), lot.title(), lot.quantity(), lot.sellCents(), lot.costsCents(),
					lot.currency(), lot.soldOn(), lot.note(), null, lot.language(), lot.sellValue());
		}
		else {
			insert(owner, lot);
		}
		if (Boolean.TRUE.equals(r.updateCollection())) {
			updateCollection(owner, lot);
		}
		return view(saved);
	}

	@Override
	public List<LedgerLotView> addPurchase(Owner owner, LedgerPurchaseRequest r) {
		if (count(owner) + r.lines().size() > MAX_LOTS) {
			throw ApiException.unprocessable("limit-reached", "Too many entries");
		}
		UUID purchase = r.lines().size() > 1 ? Ids.newId() : null;
		List<Lot> lots = new ArrayList<>();
		for (LedgerLotRequest l : r.lines()) {
			Lot x = fromRequest(owner, Ids.newId(), new LedgerLotRequest(l.itemId(), l.title(), l.hobby(), l.quantity(),
					r.currency(), l.buyCents(), r.boughtOn(), null, null, null, r.note(), null, l.language(), l.valueCents()), null);
			Lot lot = new Lot(x.id(), x.itemId(), x.hobbyId(), x.title(), x.quantity(), x.currency(), x.buyCents(), x.boughtOn(),
					null, 0, null, x.note(), null, purchase, x.language(), x.buyValue(), null);
			insert(owner, lot);
			lots.add(lot);
			if (Boolean.TRUE.equals(r.updateCollection())) {
				updateCollection(owner, lot);
			}
		}
		return views(lots);
	}

	private void updateCollection(Owner owner, Lot lot) {
		if (owner.userId() == null || lot.itemId() == null) {
			return;
		}
		if (lot.soldOn() != null) {
			transfers.giveAway(owner.userId(), lot.itemId(), lot.quantity(), lot.language());
		}
		else {
			transfers.receive(owner.userId(), lot.itemId(), lot.quantity(), lot.language(),
					lot.buyCents() == null ? null : Math.round(lot.buyCents() / (double) lot.quantity()), lot.currency(),
					lot.boughtOn());
		}
	}

	@Override
	public LedgerLotView update(Owner owner, UUID id, LedgerLotRequest r) {
		Lot lot = fromRequest(owner, id, r, lock(owner, id));
		save(lot);
		return view(lot);
	}

	/**
	 * Enlaza con {@code item} lo que se apuntó con ese nombre sin estar en el catálogo (ADR-355).
	 * @return cuántos apuntes
	 */
	int link(Owner owner, String title, UUID hobbyId, ItemSummary item, boolean addToCollection) {
		List<Lot> lots = new Filter(owner).with("lower(title) = lower(:title)", "title", title)
			.with(hobbyId == null ? "hobby_id IS NULL" : "hobby_id = :hobby", "hobby", hobbyId)
			.query("SELECT " + COLUMNS, "AND item_id IS NULL ORDER BY created_at, id FOR UPDATE")
			.query(LedgerService::lot)
			.list();
		for (Lot l : lots) {
			Lot linked = new Lot(l.id(), item.id(), item.hobbyId(), title(item), l.quantity(), l.currency(), l.buyCents(),
					l.boughtOn(), l.sellCents(), l.costsCents(), l.soldOn(), l.note(), l.source(), l.purchaseId(), l.language(),
					l.buyValue() != null || l.buyCents() == null ? l.buyValue()
							: worth(owner, item.id(), l.language(), l.quantity(), l.boughtOn(), l.currency()),
					l.sellValue() != null || l.soldOn() == null ? l.sellValue()
							: worth(owner, item.id(), l.language(), l.quantity(), l.soldOn(), l.currency()));
			save(linked);
			if (addToCollection && linked.soldOn() == null) {
				updateCollection(owner, linked);
			}
		}
		return lots.size();
	}

	@Override
	public LedgerLotView sell(Owner owner, UUID id, LedgerSaleRequest r) {
		Lot lot = lock(owner, id);
		if (lot.soldOn() != null) {
			throw ApiException.conflict("ledger-sold", "Already sold");
		}
		int n = r.quantity() == null ? lot.quantity() : r.quantity();
		if (n > lot.quantity()) {
			throw ApiException.badRequest("validation", "quantity: more than what is left");
		}
		LocalDate day = r.soldOn() == null ? LocalDate.now(clock) : r.soldOn();
		checkDays(lot.boughtOn(), day);
		String lang = r.language() == null || r.language().isBlank() ? lot.language() : language(r.language());
		Lot sold = split(owner, lot, n, r.sellCents(), r.costsCents() == null ? 0 : r.costsCents(), day, null,
				lot.source(), lang, r.valueCents() != null ? r.valueCents() : worth(owner, lot.itemId(), lang, n, day, lot.currency()));
		if (Boolean.TRUE.equals(r.updateCollection()) && owner.userId() != null && lot.itemId() != null) {
			transfers.giveAway(owner.userId(), lot.itemId(), n, lang);
		}
		return view(sold);
	}

	@Override
	public LedgerLotView reopen(Owner owner, UUID id) {
		Lot l = lock(owner, id);
		Lot open = new Lot(l.id(), l.itemId(), l.hobbyId(), l.title(), l.quantity(), l.currency(), l.buyCents(),
				l.boughtOn(), null, 0, null, l.note(), l.source(), l.purchaseId(), l.language(), l.buyValue(), null);
		save(open);
		return view(open);
	}

	@Override
	public void delete(Owner owner, UUID id) {
		lock(owner, id);
		jdbc.sql("DELETE FROM ledger_lots WHERE id = :id").param("id", id).update();
	}

	/** Algo de la colección que aún no está en el cuaderno; {@code estimated}, con lo que vale hoy. */
	private record Missing(Holding held, ItemSummary item, long cents, String currency, boolean estimated) {
	}

	private List<Missing> missing(UUID userId, String hobby) {
		if (HobbyCount.GENERAL.equals(hobby)) {
			return List.of();
		}
		Set<UUID> known = new HashSet<>(
				jdbc.sql("SELECT DISTINCT item_id FROM ledger_lots WHERE user_id = :u AND item_id IS NOT NULL")
					.param("u", userId)
					.query(UUID.class)
					.list());
		List<Holding> held = collection.holdings(userId, hobbyId(hobby))
			.stream()
			.filter(h -> !known.contains(h.itemId()))
			.toList();
		Map<UUID, ItemSummary> summaries = items.find(held.stream().map(Holding::itemId).toList());
		String currency = preferences.of(userId).currency();
		DayQuotes worth = quotes.on(userId, held.stream().filter(h -> h.unitCents() == null).map(Holding::itemId).toList(),
				LocalDate.now(clock), currency);
		List<Missing> out = new ArrayList<>();
		for (Holding h : held) {
			ItemSummary item = summaries.get(h.itemId());
			Long cents = h.unitCents() == null ? worth(worth, h) : (Long) (h.unitCents() * h.quantity());
			if (item != null && cents != null) {
				out.add(new Missing(h, item, cents, h.unitCents() == null ? currency : h.currency(), h.unitCents() == null));
			}
		}
		return out;
	}

	/** Cada copia, al precio de su idioma. */
	private static Long worth(DayQuotes day, Holding h) {
		int left = h.quantity();
		long sum = 0;
		for (Map.Entry<String, Integer> l : h.languages().entrySet()) {
			int n = Math.min(left, l.getValue());
			Long part = n <= 0 ? (Long) 0L : day.worth(h.itemId(), l.getKey(), n);
			if (part == null) {
				return null;
			}
			sum += part;
			left -= Math.max(0, n);
		}
		Long rest = left == 0 ? (Long) 0L : day.worth(h.itemId(), null, left);
		return rest == null ? null : (Long) (sum + rest);
	}

	/** Cuánto hay por traer de la colección: con su precio de compra y con lo que vale hoy (ADR-323). */
	@Transactional(readOnly = true)
	LedgerImportPreview importable(UUID userId, String hobby) {
		List<Missing> all = missing(userId, hobby);
		int estimated = (int) all.stream().filter(Missing::estimated).count();
		return new LedgerImportPreview(all.size() - estimated, estimated);
	}

	/**
	 * Trae de la colección lo que aún no está en el cuaderno: lo que tiene precio de compra y, con
	 * {@code estimated}, también lo demás por lo que vale hoy, dicho en su nota.
	 */
	int fromCollection(UUID userId, String hobby, boolean estimated) {
		Owner owner = Owner.user(userId);
		long room = MAX_LOTS - count(owner);
		List<Missing> news = missing(userId, hobby).stream()
			.filter(m -> estimated || !m.estimated())
			.limit(Math.max(0, room))
			.toList();
		String note = I18n.resolve(Map.of("es", "Con el precio del día que se trajo", "en", "Priced on the day it was imported"));
		for (Missing m : news) {
			String only = m.held().languages().size() == 1 ? m.held().languages().keySet().iterator().next() : null;
			insert(owner, new Lot(Ids.newId(), m.item().id(), m.item().hobbyId(), title(m.item()), m.held().quantity(),
					m.currency(), m.cents(), m.held().day(), null, 0, null, m.estimated() ? note : null, null, null, only, null,
					null));
		}
		return news.size();
	}

	/** Lo vendido sale de la colección; lo que costó, de lo ya apuntado o de la propia colección (ADR-232). */
	void sellFromCollection(UUID userId, LedgerSalesRequest r) {
		Owner owner = Owner.user(userId);
		if (count(owner) + r.lines().size() > MAX_LOTS) {
			throw ApiException.unprocessable("limit-reached", "Too many entries");
		}
		String currency = r.currency() == null ? preferences.of(userId).currency() : r.currency().toUpperCase(Locale.ROOT);
		if (!CURRENCY.matcher(currency).matches()) {
			throw ApiException.badRequest("validation", "currency: ISO 4217 code");
		}
		LocalDate day = r.soldOn() == null ? LocalDate.now(clock) : r.soldOn();
		checkDays(null, day);
		Map<UUID, Integer> units = r.lines()
			.stream()
			.collect(Collectors.toMap(LedgerSaleLine::itemId, LedgerService::units, Integer::sum));
		Map<UUID, Owned> owned = collection.owned(userId, units.keySet());
		units.forEach((id, n) -> {
			if (!owned.containsKey(id) || owned.get(id).quantity() < n) {
				throw ApiException.unprocessable("not-in-collection", "Not that many in the collection");
			}
		});
		Map<UUID, ItemSummary> summaries = items.find(units.keySet());
		DayQuotes worth = quotes.on(userId, units.keySet(), day, currency);
		for (LedgerSaleLine l : r.lines()) {
			ItemSummary item = summaries.get(l.itemId());
			String lang = language(l.language());
			sale(owner, l.itemId(), item.hobbyId(), title(item), units(l), l.sellCents(), 0, currency, day, null, null, lang,
					worth.worth(l.itemId(), lang, units(l)));
			transfers.giveAway(userId, l.itemId(), units(l), lang);
		}
	}

	private static int units(LedgerSaleLine l) {
		return l.quantity() == null ? 1 : l.quantity();
	}

	// --- Lo que se cierra en HobbyCenter ------------------------------------------------------------

	@Override
	public void recordSale(Owner owner, UUID itemId, UUID hobbyId, String title, int quantity, long totalCents,
			String currency, LocalDate day, String source) {
		if (!recorded(owner, source)) {
			sale(owner, itemId, hobbyId, title, quantity, totalCents, 0, currency, day, null, source, null,
					worth(owner, itemId, null, quantity, day, currency));
		}
	}

	/** @param value lo que valían todas ese día; null si no se sabe. Devuelve el primer lote vendido. */
	Lot sale(Owner owner, UUID itemId, UUID hobbyId, String title, int quantity, long totalCents, long costsCents,
			String currency, LocalDate day, String note, String source, String language, Long value) {
		int left = quantity;
		long money = totalCents;
		long costs = costsCents;
		Long worth = value;
		Lot first = null;
		// Primero las de ese idioma y, de ellas, las más antiguas
		List<Lot> open = itemId == null ? List.of() : new Filter(owner).with("item_id = :item", "item", itemId)
			.with("currency = :c", "c", currency)
			.with("(bought_on IS NULL OR bought_on <= :day)", "day", day)
			.query("SELECT " + COLUMNS, "AND sold_on IS NULL ORDER BY coalesce(language, '') <> :language, bought_on NULLS FIRST, created_at, id FOR UPDATE")
			.param("language", language == null ? "" : language)
			.query(LedgerService::lot)
			.list();
		for (Lot l : open) {
			if (left == 0) {
				break;
			}
			int n = Math.min(left, l.quantity());
			long share = share(money, n, left);
			long cost = share(costs, n, left);
			Long part = worth == null ? null : (Long) share(worth, n, left);
			Lot sold = split(owner, l, n, share, cost, day, note, source, language, part);
			first = first == null ? sold : first;
			left -= n;
			money -= share;
			costs -= cost;
			worth = worth == null ? null : (Long) (worth - part);
		}
		if (left == 0) {
			return first;
		}
		// Lo que no estaba apuntado: lo que costó según la colección, si se sabe
		Purchase paid = owner.userId() == null || itemId == null ? null
				: collection.purchases(owner.userId(), itemId).stream()
					.filter(p -> p.currency().equals(currency) && !p.day().isAfter(day))
					.findFirst()
					.orElse(null);
		Lot rest = new Lot(Ids.newId(), itemId, hobbyOf(hobbyId, itemId), cut(title), left, currency,
				paid == null ? null : paid.unitCents() * left, paid == null ? null : paid.day(), money, costs, day, note, source,
				null, language, null, worth);
		insert(owner, rest);
		return first == null ? rest : first;
	}

	@Override
	public void recordPurchase(Owner owner, UUID itemId, UUID hobbyId, String title, int quantity, long totalCents,
			String currency, LocalDate day, String source) {
		if (!recorded(owner, source)) {
			purchase(owner, itemId, hobbyId, title, quantity, totalCents, currency, day, source, null,
					worth(owner, itemId, null, quantity, day, currency));
		}
	}

	void purchase(Owner owner, UUID itemId, UUID hobbyId, String title, int quantity, long totalCents, String currency,
			LocalDate day, String source, String language, Long value) {
		insert(owner, new Lot(Ids.newId(), itemId, hobbyOf(hobbyId, itemId), cut(title), quantity, currency, totalCents, day,
				null, 0, null, null, source, null, language, value, null));
	}

	/** Lo que valen {@code quantity} ese día; null si no se sabe. */
	private Long worth(Owner owner, UUID itemId, String language, int quantity, LocalDate day, String currency) {
		return itemId == null || day == null ? null
				: quotes.on(owner.userId(), List.of(itemId), day, currency).worth(itemId, language, quantity);
	}

	private static String language(String code) {
		if (code == null || code.isBlank()) {
			return null;
		}
		String lang = code.toUpperCase(Locale.ROOT);
		if (!RecordPreferences.CARD_LANGUAGES.contains(lang)) {
			throw ApiException.badRequest("validation", "language: one of " + RecordPreferences.CARD_LANGUAGES);
		}
		return lang;
	}

	private UUID hobbyOf(UUID hobbyId, UUID itemId) {
		return hobbyId != null || itemId == null ? hobbyId : items.find(itemId).map(ItemSummary::hobbyId).orElse(null);
	}

	private boolean recorded(Owner owner, String source) {
		return source != null && new Filter(owner).with("source = :source", "source", source)
			.query("SELECT count(*)", "")
			.query(Long.class)
			.single() > 0;
	}

	/** Marca vendidas {@code n} unidades del lote; si sobran, se quedan en el suyo con su parte de lo que costó. */
	private Lot split(Owner owner, Lot l, int n, long sellCents, long costs, LocalDate day, String note,
			String source, String language, Long value) {
		String text = note == null ? l.note() : note;
		String lang = language == null ? l.language() : language;
		if (n == l.quantity()) {
			Lot sold = new Lot(l.id(), l.itemId(), l.hobbyId(), l.title(), n, l.currency(), l.buyCents(), l.boughtOn(),
					sellCents, costs, day, text, source, l.purchaseId(), lang, l.buyValue(), value);
			save(sold);
			return sold;
		}
		Long cost = l.buyCents() == null ? null : share(l.buyCents(), n, l.quantity());
		Long worth = l.buyValue() == null ? null : share(l.buyValue(), n, l.quantity());
		save(new Lot(l.id(), l.itemId(), l.hobbyId(), l.title(), l.quantity() - n, l.currency(),
				cost == null ? null : l.buyCents() - cost, l.boughtOn(), null, 0, null, l.note(), l.source(), l.purchaseId(),
				l.language(), worth == null ? null : l.buyValue() - worth, null));
		Lot sold = new Lot(Ids.newId(), l.itemId(), l.hobbyId(), l.title(), n, l.currency(), cost, l.boughtOn(), sellCents,
				costs, day, text, source, l.purchaseId(), lang, worth, value);
		insert(owner, sold);
		return sold;
	}

	/** La parte de {@code n} unidades de {@code of}; lo que no es exacto se queda en el resto. */
	static long share(long cents, int n, int of) {
		return Math.multiplyHigh(cents, n) == 0 ? cents * n / of : Math.round(cents * (n / (double) of));
	}

	// --- Piezas ----------------------------------------------------------------------------------

	private Lot fromRequest(Owner owner, UUID id, LedgerLotRequest r, Lot before) {
		ItemSummary item = r.itemId() == null ? null
				: items.find(r.itemId())
					.filter(i -> i.published() || (before != null && i.id().equals(before.itemId())))
					.orElseThrow(() -> ApiException.badRequest("validation", "itemId: unknown item"));
		String title = r.title() != null && !r.title().isBlank() ? r.title().strip() : item == null ? null : title(item);
		if (title == null) {
			throw ApiException.badRequest("validation", "title: required");
		}
		String currency = r.currency() == null || r.currency().isBlank()
				? before != null ? before.currency() : owner.userId() == null ? "EUR" : preferences.of(owner.userId()).currency()
				: r.currency().strip().toUpperCase(Locale.ROOT);
		if (!CURRENCY.matcher(currency).matches()) {
			throw ApiException.badRequest("validation", "currency: ISO 4217 code");
		}
		LocalDate today = LocalDate.now(clock);
		LocalDate sold = r.sellCents() == null ? null : r.soldOn() == null ? today : r.soldOn();
		// Sin día de compra, hoy; si ya está vendido de antes, el de la venta
		LocalDate bought = r.boughtOn() != null ? r.boughtOn()
				: r.buyCents() == null && sold != null ? null : sold != null && sold.isBefore(today) ? sold : today;
		checkDays(bought, sold);
		int quantity = r.quantity() == null ? 1 : r.quantity();
		String language = language(r.language());
		Lot same = before != null && Objects.equals(before.itemId(), r.itemId()) && before.currency().equals(currency)
				&& Objects.equals(before.language(), language) ? before : null;
		// Lo que valía: lo que diga, lo que ya estaba guardado o el precio de ese día
		Long buyValue = r.buyCents() == null ? null : sold == null && r.valueCents() != null ? r.valueCents()
				: same != null && same.buyValue() != null && Objects.equals(same.boughtOn(), bought)
						? (Long) share(same.buyValue(), quantity, same.quantity())
						: worth(owner, r.itemId(), language, quantity, bought, currency);
		Long sellValue = sold == null ? null : r.valueCents() != null ? r.valueCents()
				: same != null && same.sellValue() != null && sold.equals(same.soldOn())
						? (Long) share(same.sellValue(), quantity, same.quantity())
						: worth(owner, r.itemId(), language, quantity, sold, currency);
		return new Lot(id, r.itemId(), item != null ? item.hobbyId() : hobbyId(r.hobby()), cut(title),
				quantity, currency, r.buyCents(), bought, r.sellCents(),
				r.sellCents() == null || r.costsCents() == null ? 0 : r.costsCents(), sold,
				r.note() == null || r.note().isBlank() ? null : r.note().strip(), before == null ? null : before.source(),
				before == null ? null : before.purchaseId(), language, buyValue, sellValue);
	}

	void checkDays(LocalDate bought, LocalDate sold) {
		// Un día de margen: la persona puede ir por delante de la hora del servidor
		LocalDate limit = LocalDate.now(clock).plusDays(1);
		if ((bought != null && (bought.isAfter(limit) || bought.getYear() < 1950)) || (sold != null && sold.isAfter(limit))) {
			throw ApiException.badRequest("ledger-date", "Dates must not be in the future");
		}
		if (bought != null && sold != null && sold.isBefore(bought)) {
			throw ApiException.badRequest("ledger-date-order", "soldOn: must not be before boughtOn");
		}
	}

	UUID hobbyId(String slug) {
		if (slug == null || slug.isBlank()) {
			return null;
		}
		return hobbies.activeHobby(slug).orElseThrow(() -> ApiException.notFound("Hobby")).id();
	}

	private long count(Owner owner) {
		return new Filter(owner).query("SELECT count(*)", "").query(Long.class).single();
	}

	private Lot lock(Owner owner, UUID id) {
		return new Filter(owner).with("id = :id", "id", id)
			.query("SELECT " + COLUMNS, "FOR UPDATE")
			.query(LedgerService::lot)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Entry"));
	}

	private void insert(Owner owner, Lot l) {
		bind(jdbc.sql("""
				INSERT INTO ledger_lots (id, user_id, shop_id, item_id, hobby_id, title, quantity, currency, buy_cents,
				                         bought_on, sell_cents, costs_cents, sold_on, note, source, purchase_id,
				                         language, buy_value_cents, sell_value_cents)
				VALUES (:id, :user, :shop, :item, :hobby, :title, :quantity, :currency, :buy, :bought, :sell, :costs, :sold,
				        :note, :source, :purchase, :language, :buyValue, :sellValue)
				"""), l).param("purchase", l.purchaseId(), Types.OTHER).param("user", owner.userId(), Types.OTHER).param("shop", owner.shopId(), Types.OTHER).update();
	}

	private void save(Lot l) {
		bind(jdbc.sql("""
				UPDATE ledger_lots SET item_id = :item, hobby_id = :hobby, title = :title, quantity = :quantity,
				       currency = :currency, buy_cents = :buy, bought_on = :bought, sell_cents = :sell, costs_cents = :costs,
				       sold_on = :sold, note = :note, source = :source, language = :language,
				       buy_value_cents = :buyValue, sell_value_cents = :sellValue, updated_at = now()
				WHERE id = :id
				"""), l).update();
	}

	private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec sql, Lot l) {
		return sql.param("id", l.id())
			.param("item", l.itemId(), Types.OTHER)
			.param("hobby", l.hobbyId(), Types.OTHER)
			.param("title", l.title())
			.param("quantity", l.quantity())
			.param("currency", l.currency())
			.param("buy", l.buyCents(), Types.BIGINT)
			.param("bought", l.boughtOn(), Types.DATE)
			.param("sell", l.sellCents(), Types.BIGINT)
			.param("costs", l.costsCents())
			.param("sold", l.soldOn(), Types.DATE)
			.param("note", l.note(), Types.VARCHAR)
			.param("source", l.source(), Types.VARCHAR)
			.param("language", l.language(), Types.VARCHAR)
			.param("buyValue", l.buyValue(), Types.BIGINT)
			.param("sellValue", l.sellValue(), Types.BIGINT);
	}

	private static Lot lot(ResultSet rs, int n) throws SQLException {
		return new Lot(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
				rs.getObject("hobby_id", UUID.class), rs.getString("title"), rs.getInt("quantity"), rs.getString("currency"),
				rs.getObject("buy_cents", Long.class), rs.getObject("bought_on", LocalDate.class),
				rs.getObject("sell_cents", Long.class), rs.getLong("costs_cents"), rs.getObject("sold_on", LocalDate.class),
				rs.getString("note"), rs.getString("source"), rs.getObject("purchase_id", UUID.class),
				rs.getString("language"), rs.getObject("buy_value_cents", Long.class), rs.getObject("sell_value_cents", Long.class));
	}

	private LedgerLotView view(Lot lot) {
		return views(List.of(lot)).getFirst();
	}

	private List<LedgerLotView> views(List<Lot> lots) {
		return views(lots, Map.of());
	}

	/** Lote sin enlazar → lo que hay en el catálogo de su hobby con un nombre casi igual. */
	private Map<UUID, ItemSummary> matches(List<Lot> lots) {
		Map<UUID, List<Lot>> byHobby = lots.stream()
			.filter(l -> l.itemId() == null && l.hobbyId() != null)
			.collect(Collectors.groupingBy(Lot::hobbyId));
		Map<UUID, ItemSummary> out = new HashMap<>();
		if (byHobby.isEmpty()) {
			return out;
		}
		for (ContentTypeSummary type : hobbies.contentTypes()) {
			List<Lot> own = byHobby.getOrDefault(type.hobbyId(), List.of());
			if (own.isEmpty()) {
				continue;
			}
			Map<Wanted, SimilarItem> found = items.similarItems(type.id(), null,
					own.stream().map(l -> Wanted.title(l.title())).collect(Collectors.toSet()));
			for (Lot l : own) {
				SimilarItem s = found.get(Wanted.title(l.title()));
				if (s != null && !s.conflict()) {
					out.putIfAbsent(l.id(), s.item());
				}
			}
		}
		return out;
	}

	private List<LedgerLotView> views(List<Lot> lots, Map<UUID, ItemSummary> matches) {
		Map<UUID, ItemSummary> summaries = items
			.find(lots.stream().map(Lot::itemId).filter(Objects::nonNull).collect(Collectors.toSet()));
		Map<UUID, ItemValue> values = values(lots.stream().filter(l -> l.soldOn() == null).toList());
		Function<ItemSummary, String> details = details();
		Map<UUID, String> slugs = slugs();
		return lots.stream().map(l -> {
			Optional<ItemSummary> item = Optional.ofNullable(l.itemId()).map(summaries::get);
			return new LedgerLotView(l.id(), l.itemId(), l.title(),
					item.map(details).orElse(null),
					l.hobbyId() == null ? null : slugs.get(l.hobbyId()),
					item.map(i -> FileCatalog.thumbUrl(i.coverFileId())).orElse(null), l.quantity(), l.currency(), l.buyCents(),
					l.boughtOn(), l.sellCents(), l.costsCents(), l.soldOn(), l.note(), l.profit(),
					l.soldOn() == null ? valueOf(l, values) : null, l.source() != null, l.purchaseId(), l.language(),
					l.buyValue(), l.sellValue(), Optional.ofNullable(matches.get(l.id()))
						.map(i -> new LedgerMatchView(i.id(), title(i), details.apply(i), FileCatalog.thumbUrl(i.coverFileId())))
						.orElse(null));
		}).toList();
	}

	/** Qué edición es, si es una carta. */
	Function<ItemSummary, String> details() {
		Map<UUID, ContentTypeSummary> types = hobbies.contentTypes()
			.stream()
			.collect(Collectors.toMap(ContentTypeSummary::id, Function.identity()));
		return i -> types.containsKey(i.contentTypeId()) && types.get(i.contentTypeId()).setGrouping() != null
				? items.distinction(i) : null;
	}

	Map<UUID, String> slugs() {
		return hobbies.hobbySlugs();
	}

	private Map<UUID, ItemValue> values(List<Lot> open) {
		return collection.values(open.stream().map(Lot::itemId).filter(Objects::nonNull).collect(Collectors.toSet()));
	}

	private static Long valueOf(Lot l, Map<UUID, ItemValue> values) {
		ItemValue v = l.itemId() == null ? null : values.get(l.itemId());
		return v == null || !v.currency().equals(l.currency()) ? null : v.unitCents() * l.quantity();
	}

	static String title(ItemSummary item) {
		String localized = I18n.resolve(item.titleI18n());
		return cut(localized != null ? localized : item.title());
	}

	static String cut(String title) {
		return title.length() > 300 ? title.substring(0, 300) : title;
	}

	/** Condiciones sobre los lotes de un cuaderno, con sus parámetros. */
	private final class Filter {

		private final StringBuilder where = new StringBuilder();

		private final Map<String, Object> params = new HashMap<>();

		Filter(Owner owner) {
			where.append(owner.userId() != null ? "user_id = :owner" : "shop_id = :owner");
			params.put("owner", owner.userId() != null ? owner.userId() : owner.shopId());
		}

		void and(String condition) {
			where.append(" AND ").append(condition);
		}

		void and(String condition, String name, Object value) {
			and(condition);
			params.put(name, value);
		}

		Filter with(String condition, String name, Object value) {
			and(condition, name, value);
			return this;
		}

		void hobby(String slug) {
			if (HobbyCount.GENERAL.equals(slug)) {
				and("hobby_id IS NULL");
				return;
			}
			UUID hobbyId = hobbyId(slug);
			if (hobbyId != null) {
				and("hobby_id = :hobby", "hobby", hobbyId);
			}
		}

		JdbcClient.StatementSpec query(String select, String tail) {
			return jdbc.sql(select + " FROM ledger_lots WHERE " + where + " " + tail).params(params);
		}

	}

}
