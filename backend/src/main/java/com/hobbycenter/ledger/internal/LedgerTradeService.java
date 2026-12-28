package com.hobbycenter.ledger.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.CollectionInsights.ItemValue;
import com.hobbycenter.collection.CollectionTransfers;
import com.hobbycenter.collection.ItemPrices;
import com.hobbycenter.collection.ItemPrices.DayPrice;
import com.hobbycenter.collection.PriceWatch;
import com.hobbycenter.collection.RecordPreferences;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.ledger.LedgerBooks.Owner;
import com.hobbycenter.ledger.TradeBooks;
import com.hobbycenter.ledger.internal.ItemQuotes.Quote;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.HobbyCount;
import com.hobbycenter.shared.web.PageResponse;

/** Intercambios con sus precios guardados y su evolución (ADR-203). */
@Service
@Transactional
class LedgerTradeService implements TradeBooks, PriceWatch {

	static final int MAX_TRADES = 10_000;

	/** Puntos de la gráfica, como mucho. */
	static final int MAX_POINTS = 120;

	/** Items de una consulta de precios. */
	static final int MAX_QUOTES = 100;

	record Trade(UUID id, UUID userId, UUID shopId, LocalDate day, String place, String person, String note,
			String currency, long givenCash, long receivedCash, boolean inAccounts, String source) {
	}

	record Line(UUID id, UUID tradeId, TradeSide side, UUID itemId, UUID hobbyId, String title, int quantity,
			String language, Long unitCents, Long marketCents, String marketCurrency) {

		Long at(Long cents, String currency) {
			return unitCents == null ? null : (Long) ItemPrices.follow(unitCents, marketCents, marketCurrency, cents, currency);
		}

	}

	private final JdbcClient jdbc;

	private final LedgerService ledger;

	private final ItemCatalog items;

	private final CollectionInsights collection;

	private final CollectionTransfers transfers;

	private final ItemPrices prices;

	private final RecordPreferences preferences;

	private final ItemQuotes quotes;

	private final Clock clock;

	LedgerTradeService(JdbcClient jdbc, LedgerService ledger, ItemCatalog items, CollectionInsights collection,
			CollectionTransfers transfers, ItemPrices prices, RecordPreferences preferences, ItemQuotes quotes,
			Clock clock) {
		this.jdbc = jdbc;
		this.ledger = ledger;
		this.items = items;
		this.collection = collection;
		this.transfers = transfers;
		this.prices = prices;
		this.preferences = preferences;
		this.quotes = quotes;
		this.clock = clock;
	}

	@Override
	@Transactional(readOnly = true)
	public Collection<UUID> watchedItems() {
		return jdbc.sql("SELECT DISTINCT item_id FROM ledger_trade_lines WHERE item_id IS NOT NULL AND unit_cents IS NOT NULL")
			.query(UUID.class)
			.list();
	}

	// --- Leer ------------------------------------------------------------------------------------

	@Override
	@Transactional(readOnly = true)
	public PageResponse<LedgerTradeView> trades(Owner owner, String hobby, String q, int page, int size) {
		int n = Math.clamp(size, 1, 50);
		int p = Math.max(0, page);
		Map<String, Object> params = new HashMap<>();
		StringBuilder where = new StringBuilder(owned(owner, params));
		where.append(ofHobby(hobby, params));
		if (q != null && !q.isBlank()) {
			where.append(" AND (t.place ILIKE :q OR t.person ILIKE :q OR EXISTS (SELECT 1 FROM ledger_trade_lines l"
					+ " WHERE l.trade_id = t.id AND l.title ILIKE :q))");
			params.put("q", "%" + q.strip().replaceAll("([\\\\%_])", "\\\\$1") + "%");
		}
		long total = jdbc.sql("SELECT count(*) FROM ledger_trades t WHERE " + where).params(params).query(Long.class).single();
		List<Trade> trades = jdbc
			.sql("SELECT t.* FROM ledger_trades t WHERE " + where + " ORDER BY traded_on DESC, created_at DESC, id LIMIT " + n
					+ " OFFSET " + (long) p * n)
			.params(params)
			.query(LedgerTradeService::trade)
			.list();
		return new PageResponse<>(views(trades), p, n, total, (int) Math.ceilDiv(total, n));
	}

	@Override
	@Transactional(readOnly = true)
	public LedgerTradeStatsView tradeStats(Owner owner, String hobby) {
		Map<String, Object> params = new HashMap<>();
		String where = owned(owner, params);
		where += ofHobby(hobby, params);
		List<Trade> all = jdbc.sql("SELECT t.* FROM ledger_trades t WHERE " + where).params(params).query(LedgerTradeService::trade).list();
		String currency = all.stream()
			.collect(Collectors.groupingBy(Trade::currency, TreeMap::new, Collectors.counting()))
			.entrySet()
			.stream()
			.max(Map.Entry.comparingByValue())
			.map(Map.Entry::getKey)
			.orElse(owner.userId() == null ? "EUR" : preferences.of(owner.userId()).currency());
		List<Trade> same = all.stream().filter(t -> t.currency().equals(currency)).toList();
		Map<UUID, List<Line>> lines = lines(same);
		Map<UUID, ItemValue> now = now(lines.values().stream().flatMap(List::stream).toList());
		int priced = 0;
		long then = 0;
		long today = 0;
		long paid = 0;
		long got = 0;
		long sold = 0;
		long soldValue = 0;
		for (Trade t : same) {
			List<Line> own = lines.getOrDefault(t.id(), List.of());
			if (own.stream().anyMatch(l -> l.unitCents() == null)) {
				continue;
			}
			priced++;
			long cash = t.receivedCash() - t.givenCash();
			long received = own.stream().filter(l -> l.side() == TradeSide.RECEIVED).mapToLong(l -> l.unitCents() * l.quantity()).sum();
			long put = own.stream().filter(l -> l.side() == TradeSide.GIVEN).mapToLong(l -> l.unitCents() * l.quantity()).sum() - cash;
			// Si me dan dinero, estoy vendiendo: lo que me llevo (cosas y dinero) entre lo que doy (ADR-323)
			if (cash > 0) {
				sold += received + cash;
				soldValue += put + cash;
			}
			else if (received > 0) {
				paid += put;
				got += received;
			}
			then += cash;
			today += cash;
			for (Line l : own) {
				int sign = l.side() == TradeSide.RECEIVED ? l.quantity() : -l.quantity();
				then += l.unitCents() * sign;
				today += nowOf(l, now) * sign;
			}
		}
		return new LedgerTradeStatsView(currency, same.size(), priced, then, today, paid, got, sold, soldValue);
	}

	@Override
	@Transactional(readOnly = true)
	public LedgerTradeView trade(Owner owner, UUID id) {
		return views(List.of(find(owner, id, false))).getFirst();
	}

	@Override
	@Transactional(readOnly = true)
	public List<LedgerTradePointView> tradeHistory(Owner owner, UUID id) {
		Trade t = find(owner, id, false);
		List<Line> lines = lines(List.of(t)).getOrDefault(id, List.of());
		LocalDate today = LocalDate.now(clock);
		Map<UUID, List<DayPrice>> days = prices.days(itemIds(lines));
		Map<UUID, ItemValue> now = now(lines);
		TreeSet<LocalDate> when = new TreeSet<>();
		days.values().forEach(l -> l.stream().map(DayPrice::day).filter(d -> d.isAfter(t.day()) && d.isBefore(today)).forEach(when::add));
		List<LocalDate> picked = sample(new ArrayList<>(when));
		picked.addFirst(t.day());
		if (today.isAfter(t.day())) {
			picked.add(today);
		}
		return picked.stream().map(d -> {
			long given = t.givenCash();
			long received = t.receivedCash();
			for (Line l : lines) {
				if (l.unitCents() == null) {
					continue;
				}
				long unit = d.equals(t.day()) ? l.unitCents() : d.equals(today) ? nowOf(l, now) : on(l, t.day(), d, days);
				if (l.side() == TradeSide.GIVEN) {
					given += unit * l.quantity();
				}
				else {
					received += unit * l.quantity();
				}
			}
			return new LedgerTradePointView(d, given, received);
		}).toList();
	}

	/** Lo que valía el día {@code d}: el último precio apuntado desde el intercambio. */
	private static long on(Line l, LocalDate traded, LocalDate d, Map<UUID, List<DayPrice>> days) {
		DayPrice last = null;
		for (DayPrice p : l.itemId() == null ? List.<DayPrice>of() : days.getOrDefault(l.itemId(), List.of())) {
			if (p.day().isAfter(d)) {
				break;
			}
			if (p.day().isAfter(traded)) {
				last = p;
			}
		}
		return last == null ? l.unitCents() : l.at(last.cents(), last.currency());
	}

	private static List<LocalDate> sample(List<LocalDate> days) {
		int room = MAX_POINTS - 2;
		if (days.size() <= room) {
			return days;
		}
		List<LocalDate> out = new ArrayList<>();
		for (int i = 0; i < room; i++) {
			out.add(days.get((int) ((long) i * (days.size() - 1) / (room - 1))));
		}
		return out;
	}

	@Override
	@Transactional(readOnly = true)
	public List<LedgerQuoteView> quotes(UUID userId, Collection<UUID> itemIds, LocalDate day, String currency) {
		Set<UUID> ids = new LinkedHashSet<>(itemIds);
		if (ids.size() > MAX_QUOTES) {
			throw ApiException.badRequest("validation", "itemIds: at most " + MAX_QUOTES);
		}
		String to = currency == null || currency.isBlank() ? preferences.of(userId).currency() : code(currency);
		Map<UUID, Quote> found = quotes.quote(ids, day == null ? LocalDate.now(clock) : day, to);
		Map<UUID, Map<String, Long>> languages = quotes.languages(userId, ids, found, to);
		return ids.stream().map(id -> {
			Quote q = found.get(id);
			return new LedgerQuoteView(id, q == null ? null : q.cents(), q == null ? null : q.day(),
					languages.getOrDefault(id, Map.of()));
		}).toList();
	}

	// --- Apuntar ---------------------------------------------------------------------------------

	@Override
	public LedgerTradeView addTrade(Owner owner, LedgerTradeRequest r) {
		if (jdbc.sql("SELECT count(*) FROM ledger_trades t WHERE " + (owner.userId() != null ? "user_id" : "shop_id") + " = :owner")
			.param("owner", id(owner))
			.query(Long.class)
			.single() >= MAX_TRADES) {
			throw ApiException.unprocessable("limit-reached", "Too many trades");
		}
		Trade t = fromRequest(owner, Ids.newId(), r, null);
		List<Line> lines = fromRequest(owner, t, r.lines(), List.of());
		insert(t);
		insertLines(lines);
		prices.record(itemIds(lines));
		if (t.inAccounts()) {
			account(owner, t, lines);
		}
		if (Boolean.TRUE.equals(r.updateCollection()) && owner.userId() != null) {
			boolean bought = lines.stream().allMatch(l -> l.side() == TradeSide.RECEIVED);
			long[] paid = bought ? shares(lines, t.givenCash() - t.receivedCash()) : null;
			for (int i = 0; i < lines.size(); i++) {
				Line l = lines.get(i);
				if (l.itemId() == null) {
					continue;
				}
				if (l.side() == TradeSide.GIVEN) {
					transfers.giveAway(owner.userId(), l.itemId(), l.quantity(), l.language());
				}
				else {
					transfers.receive(owner.userId(), l.itemId(), l.quantity(), l.language(),
							bought ? (Long) Math.round((double) paid[i] / l.quantity()) : l.unitCents(), t.currency(), t.day());
				}
			}
		}
		return views(List.of(t)).getFirst();
	}

	@Override
	public LedgerTradeView updateTrade(Owner owner, UUID id, LedgerTradeRequest r) {
		Trade before = find(owner, id, true);
		Trade t = fromRequest(owner, id, r, before);
		List<Line> was = lines(List.of(before)).getOrDefault(id, List.of());
		List<Line> lines = fromRequest(owner, t, r.lines(), was);
		if (before.inAccounts()) {
			unaccount(owner, id);
		}
		jdbc.sql("""
				UPDATE ledger_trades SET traded_on = :day, place = :place, person = :person, note = :note, currency = :currency,
				  given_cash_cents = :given, received_cash_cents = :received, in_accounts = :accounts, updated_at = now()
				WHERE id = :id
				""")
			.param("id", id)
			.param("day", t.day())
			.param("place", t.place(), Types.VARCHAR)
			.param("person", t.person(), Types.VARCHAR)
			.param("note", t.note(), Types.VARCHAR)
			.param("currency", t.currency())
			.param("given", t.givenCash())
			.param("received", t.receivedCash())
			.param("accounts", t.inAccounts())
			.update();
		jdbc.sql("DELETE FROM ledger_trade_lines WHERE trade_id = :id").param("id", id).update();
		insertLines(lines);
		prices.record(itemIds(lines));
		if (t.inAccounts()) {
			account(owner, t, lines);
		}
		return views(List.of(t)).getFirst();
	}

	@Override
	public LedgerLinkView link(Owner owner, LedgerLinkRequest r) {
		ItemSummary item = items.find(r.itemId())
			.filter(ItemSummary::published)
			.orElseThrow(() -> ApiException.badRequest("validation", "itemId: unknown item"));
		String title = r.title().strip();
		UUID hobbyId = ledger.hobbyId(r.hobby());
		int linked = ledger.link(owner, title, hobbyId, item, Boolean.TRUE.equals(r.updateCollection()));

		record Open(UUID id, LocalDate day, String currency) {
		}
		Map<String, Object> params = new HashMap<>();
		String mine = owned(owner, params);
		params.put("title", title);
		params.put("hobby", hobbyId);
		List<Open> lines = jdbc
			.sql("SELECT l.id, t.traded_on AS day, t.currency FROM ledger_trade_lines l JOIN ledger_trades t ON t.id = l.trade_id WHERE "
					+ mine + " AND l.item_id IS NULL AND lower(l.title) = lower(:title) AND l.hobby_id "
					+ (hobbyId == null ? "IS NULL" : "= :hobby") + " FOR UPDATE")
			.params(params)
			.query(Open.class)
			.list();
		for (Open l : lines) {
			// Con el precio de mercado de ese día se sigue cuánto sube o baja; uno de después no vale
			Quote q = quotes.quote(List.of(item.id()), l.day(), l.currency()).get(item.id());
			boolean then = q != null && q.market() != null && !q.day().isAfter(l.day());
			jdbc.sql("""
					UPDATE ledger_trade_lines SET item_id = :item, hobby_id = :hobby, title = :title,
					       market_cents = :market, market_currency = :currency WHERE id = :id
					""")
				.param("id", l.id())
				.param("item", item.id())
				.param("hobby", item.hobbyId())
				.param("title", LedgerService.title(item))
				.param("market", then ? q.market() : null, Types.BIGINT)
				.param("currency", then ? q.marketCurrency() : null, Types.VARCHAR)
				.update();
		}
		if (!lines.isEmpty()) {
			prices.record(Set.of(item.id()));
		}
		if (linked + lines.size() == 0) {
			throw ApiException.notFound("Entry");
		}
		return new LedgerLinkView(linked + lines.size(), ledger.slugs().get(item.hobbyId()));
	}

	@Override
	public void deleteTrade(Owner owner, UUID id) {
		Trade t = find(owner, id, true);
		if (t.inAccounts()) {
			unaccount(owner, id);
		}
		jdbc.sql("DELETE FROM ledger_trades WHERE id = :id").param("id", id).update();
	}

	@Override
	public boolean recordTrade(Owner owner, List<TradedThing> things, String person, long givenCashCents,
			long receivedCashCents, String currency, LocalDate day, String source) {
		Optional<Boolean> known = jdbc
			.sql("SELECT in_accounts FROM ledger_trades t WHERE " + (owner.userId() != null ? "user_id" : "shop_id")
					+ " = :owner AND source = :source")
			.param("owner", id(owner))
			.param("source", source)
			.query(Boolean.class)
			.optional();
		if (known.isPresent()) {
			return known.get();
		}
		Map<UUID, Quote> found = quotes.quote(things.stream().map(TradedThing::itemId).filter(Objects::nonNull).collect(Collectors.toSet()),
				day, currency);
		UUID id = Ids.newId();
		List<Line> lines = things.stream().map(x -> {
			Quote q = x.itemId() == null ? null : found.get(x.itemId());
			return new Line(Ids.newId(), id, x.side(), x.itemId(), x.hobbyId(), LedgerService.cut(x.title()), x.quantity(), null,
					q == null ? null : q.cents(), q == null ? null : q.market(), q == null || q.market() == null ? null : q.marketCurrency());
		}).toList();
		boolean priced = lines.stream().noneMatch(l -> l.unitCents() == null);
		boolean accounts = priced && (owner.userId() == null || preferences.of(owner.userId()).tradesInAccounts());
		Trade t = new Trade(id, owner.userId(), owner.shopId(), day, null, person, null, currency, givenCashCents,
				receivedCashCents, accounts, source);
		insert(t);
		insertLines(lines);
		prices.record(itemIds(lines));
		if (accounts) {
			account(owner, t, lines);
		}
		return accounts;
	}

	// --- En las cuentas --------------------------------------------------------------------------

	/**
	 * Lo recibido, comprado por lo que vale; lo dado, vendido por lo que se ha sacado de ello (lo recibido
	 * más el dinero que dan, menos el que se pone). Así el balance es justo el dinero que ha cambiado de manos.
	 * Si un lado es solo dinero es una venta o una compra: el dinero se reparte entre las cosas (ADR-276), y se
	 * guarda lo que valían; en un intercambio el porcentaje es del conjunto y lo dice él (ADR-295).
	 */
	private void account(Owner owner, Trade t, List<Line> lines) {
		List<Line> given = lines.stream().filter(l -> l.side() == TradeSide.GIVEN).toList();
		List<Line> received = lines.stream().filter(l -> l.side() == TradeSide.RECEIVED).toList();
		long[] costs = given.isEmpty() ? shares(received, t.givenCash() - t.receivedCash())
				: received.stream().mapToLong(l -> l.unitCents() * l.quantity()).toArray();
		long[] shares = shares(given, LongStream.of(costs).sum() + t.receivedCash() - t.givenCash());
		for (int i = 0; i < given.size(); i++) {
			Line l = given.get(i);
			ledger.sale(owner, l.itemId(), l.hobbyId(), l.title(), l.quantity(), shares[i], 0, t.currency(), t.day(), null,
					source(t.id(), 'g', i), l.language(), received.isEmpty() ? worth(l) : null);
		}
		for (int i = 0; i < received.size(); i++) {
			Line l = received.get(i);
			ledger.purchase(owner, l.itemId(), l.hobbyId(), l.title(), l.quantity(), costs[i], t.currency(), t.day(),
					source(t.id(), 'r', i), l.language(), given.isEmpty() ? worth(l) : null);
		}
	}

	private static Long worth(Line l) {
		return l.unitCents() == null || l.unitCents() == 0 ? null : (Long) (l.unitCents() * l.quantity());
	}

	/** El dinero, repartido según lo que vale cada cosa; la que no tiene precio cuenta como la media de las demás. */
	private static long[] shares(List<Line> lines, long money) {
		double mean = lines.stream().filter(l -> l.unitCents() != null).mapToLong(Line::unitCents).average().orElse(0);
		return split(Math.max(0, money),
				lines.stream().mapToLong(l -> (l.unitCents() == null ? Math.round(mean) : l.unitCents()) * l.quantity()).toArray(),
				lines.stream().mapToInt(Line::quantity).toArray());
	}

	/** Reparte {@code total} según el peso (o las unidades, si nada pesa); la suma es exacta. */
	static long[] split(long total, long[] weights, int[] units) {
		double sum = LongStream.of(weights).asDoubleStream().sum();
		double all = sum > 0 ? sum : java.util.stream.IntStream.of(units).sum();
		long[] out = new long[weights.length];
		double done = 0;
		long given = 0;
		for (int i = 0; i < out.length; i++) {
			done += sum > 0 ? weights[i] : units[i];
			long until = i == out.length - 1 ? total : Math.round(total * (done / all));
			out[i] = until - given;
			given = until;
		}
		return out;
	}

	private static String source(UUID trade, char side, int n) {
		return "trade:" + trade + ":" + side + n;
	}

	/** Lo comprado que sigue ahí se borra y lo vendido vuelve a estar sin vender. */
	private void unaccount(Owner owner, UUID id) {
		String mine = (owner.userId() != null ? "user_id" : "shop_id") + " = :owner AND source LIKE :source";
		jdbc.sql("DELETE FROM ledger_lots WHERE " + mine + " AND sold_on IS NULL")
			.param("owner", id(owner))
			.param("source", "trade:" + id + ":r%")
			.update();
		// Sin coste ni día de compra: no estaba apuntado, lo puso el intercambio
		jdbc.sql("DELETE FROM ledger_lots WHERE " + mine + " AND buy_cents IS NULL AND bought_on IS NULL")
			.param("owner", id(owner))
			.param("source", "trade:" + id + ":g%")
			.update();
		jdbc.sql("UPDATE ledger_lots SET sell_cents = NULL, sell_value_cents = NULL, sold_on = NULL, costs_cents = 0, source = NULL, updated_at = now() WHERE "
				+ mine)
			.param("owner", id(owner))
			.param("source", "trade:" + id + ":g%")
			.update();
	}

	// --- Piezas ----------------------------------------------------------------------------------

	private Trade fromRequest(Owner owner, UUID id, LedgerTradeRequest r, Trade before) {
		LocalDate day = r.tradedOn() != null ? r.tradedOn() : before != null ? before.day() : LocalDate.now(clock);
		ledger.checkDays(null, day);
		if (day.getYear() < 1950) {
			throw ApiException.badRequest("ledger-date", "tradedOn: too long ago");
		}
		String currency = r.currency() != null && !r.currency().isBlank() ? code(r.currency()) : before != null
				? before.currency() : owner.userId() == null ? "EUR" : preferences.of(owner.userId()).currency();
		return new Trade(id, owner.userId(), owner.shopId(), day, text(r.place()), text(r.person()), text(r.note()), currency,
				r.givenCashCents() == null ? 0 : r.givenCashCents(), r.receivedCashCents() == null ? 0 : r.receivedCashCents(),
				Boolean.TRUE.equals(r.inAccounts()), before == null ? null : before.source());
	}

	private List<Line> fromRequest(Owner owner, Trade t, List<LedgerTradeLineRequest> in, List<Line> before) {
		// Un lado puede ser solo dinero: es vender o comprar varias cosas de una vez (ADR-276)
		boolean gives = in.stream().anyMatch(l -> l.side() == TradeSide.GIVEN);
		boolean gets = in.stream().anyMatch(l -> l.side() == TradeSide.RECEIVED);
		if (!gives && t.givenCash() <= t.receivedCash() || !gets && t.receivedCash() <= t.givenCash()) {
			throw ApiException.badRequest("ledger-trade-sides", "something, or money, on each side");
		}
		Map<UUID, Line> was = before.stream().collect(Collectors.toMap(Line::id, Function.identity()));
		Set<UUID> ids = in.stream().map(LedgerTradeLineRequest::itemId).filter(Objects::nonNull).collect(Collectors.toSet());
		Map<UUID, ItemSummary> summaries = items.find(ids);
		Map<UUID, Quote> found = quotes.quote(ids, t.day(), t.currency());
		Map<UUID, Map<String, Long>> languages = owner.userId() == null ? Map.of()
				: quotes.languages(owner.userId(), ids, found, t.currency());
		List<Line> out = new ArrayList<>();
		for (LedgerTradeLineRequest l : in) {
			Line old = l.id() == null ? null : was.remove(l.id());
			boolean same = old != null && Objects.equals(old.itemId(), l.itemId());
			ItemSummary item = l.itemId() == null ? null : summaries.get(l.itemId());
			if (l.itemId() != null && !same && (item == null || !item.published())) {
				throw ApiException.badRequest("validation", "itemId: unknown item");
			}
			String title = l.title() != null && !l.title().isBlank() ? l.title().strip()
					: item != null ? LedgerService.title(item) : same ? old.title() : null;
			if (title == null) {
				throw ApiException.badRequest("validation", "title: required");
			}
			String language = l.language() == null || l.language().isBlank() ? null : l.language().toUpperCase(Locale.ROOT);
			if (language != null && !RecordPreferences.CARD_LANGUAGES.contains(language)) {
				throw ApiException.badRequest("validation", "language: one of " + RecordPreferences.CARD_LANGUAGES);
			}
			Quote q = l.itemId() == null ? null : found.get(l.itemId());
			Long unit = l.unitCents() != null ? l.unitCents() : q == null ? null
					: languages.getOrDefault(l.itemId(), Map.of()).getOrDefault(language == null ? "" : language, q.cents());
			// Lo que ya estaba conserva el precio de mercado de cuando se apuntó
			boolean keep = same && old.marketCents() != null;
			Long market = keep ? old.marketCents() : q == null ? null : q.market();
			String marketCurrency = keep ? old.marketCurrency() : market == null ? null : q.marketCurrency();
			out.add(new Line(same ? old.id() : Ids.newId(), t.id(), l.side(), l.itemId(),
					item != null ? item.hobbyId() : same ? old.hobbyId() : ledger.hobbyId(l.hobby()), LedgerService.cut(title),
					l.quantity() == null ? 1 : l.quantity(), language, unit, market, marketCurrency));
		}
		if (gives && gets && t.inAccounts() && out.stream().anyMatch(l -> l.unitCents() == null)) {
			throw ApiException.badRequest("ledger-trade-prices", "lines: every price is needed to count it in the accounts");
		}
		return out;
	}

	private static String code(String currency) {
		String c = currency.strip().toUpperCase(Locale.ROOT);
		if (!c.matches("[A-Z]{3}")) {
			throw ApiException.badRequest("validation", "currency: ISO 4217 code");
		}
		return c;
	}

	private static String text(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

	private static UUID id(Owner owner) {
		return owner.userId() != null ? owner.userId() : owner.shopId();
	}

	private static String owned(Owner owner, Map<String, Object> params) {
		params.put("owner", id(owner));
		return "t." + (owner.userId() != null ? "user_id" : "shop_id") + " = :owner";
	}

	/** Con algo de ese hobby; {@link HobbyCount#GENERAL}, sin nada de ninguno. */
	private String ofHobby(String slug, Map<String, Object> params) {
		if (HobbyCount.GENERAL.equals(slug)) {
			return " AND NOT EXISTS (SELECT 1 FROM ledger_trade_lines l WHERE l.trade_id = t.id AND l.hobby_id IS NOT NULL)";
		}
		UUID hobbyId = ledger.hobbyId(slug);
		if (hobbyId == null) {
			return "";
		}
		params.put("hobby", hobbyId);
		return " AND EXISTS (SELECT 1 FROM ledger_trade_lines l WHERE l.trade_id = t.id AND l.hobby_id = :hobby)";
	}

	private Trade find(Owner owner, UUID id, boolean lock) {
		Map<String, Object> params = new HashMap<>();
		String where = owned(owner, params);
		params.put("id", id);
		return jdbc.sql("SELECT t.* FROM ledger_trades t WHERE t.id = :id AND " + where + (lock ? " FOR UPDATE" : ""))
			.params(params)
			.query(LedgerTradeService::trade)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Trade"));
	}

	private Map<UUID, List<Line>> lines(List<Trade> trades) {
		return trades.isEmpty() ? Map.of()
				: jdbc.sql("SELECT * FROM ledger_trade_lines WHERE trade_id IN (:ids) ORDER BY trade_id, position")
					.param("ids", trades.stream().map(Trade::id).toList())
					.query(LedgerTradeService::line)
					.list()
					.stream()
					.collect(Collectors.groupingBy(Line::tradeId));
	}

	private static Set<UUID> itemIds(Collection<Line> lines) {
		return lines.stream().map(Line::itemId).filter(Objects::nonNull).collect(Collectors.toSet());
	}

	private Map<UUID, ItemValue> now(Collection<Line> lines) {
		Set<UUID> ids = itemIds(lines.stream().filter(l -> l.unitCents() != null && l.marketCents() != null).toList());
		return ids.isEmpty() ? Map.of() : collection.values(ids);
	}

	private static long nowOf(Line l, Map<UUID, ItemValue> now) {
		ItemValue v = l.itemId() == null ? null : now.get(l.itemId());
		return v == null ? l.unitCents() : l.at(v.unitCents(), v.currency());
	}

	private List<LedgerTradeView> views(List<Trade> trades) {
		Map<UUID, List<Line>> lines = lines(trades);
		List<Line> all = lines.values().stream().flatMap(List::stream).toList();
		Map<UUID, ItemSummary> summaries = items.find(itemIds(all));
		Map<UUID, ItemValue> now = now(all);
		Function<ItemSummary, String> details = ledger.details();
		Map<UUID, String> slugs = ledger.slugs();
		return trades.stream().map(t -> {
			List<Line> own = lines.getOrDefault(t.id(), List.of());
			int unpriced = (int) own.stream().filter(l -> l.unitCents() == null).count();
			long[] then = { t.givenCash(), t.receivedCash() };
			long[] today = then.clone();
			List<LedgerTradeLineView> given = new ArrayList<>();
			List<LedgerTradeLineView> received = new ArrayList<>();
			for (Line l : own) {
				int side = l.side() == TradeSide.GIVEN ? 0 : 1;
				ItemSummary item = l.itemId() == null ? null : summaries.get(l.itemId());
				Long unitNow = l.unitCents() == null ? null : (Long) nowOf(l, now);
				if (unitNow != null) {
					then[side] += l.unitCents() * l.quantity();
					today[side] += unitNow * l.quantity();
				}
				(side == 0 ? given : received).add(new LedgerTradeLineView(l.id(), l.itemId(), l.title(),
						item == null ? null : details.apply(item), l.hobbyId() == null ? null : slugs.get(l.hobbyId()),
						item == null ? null : FileCatalog.thumbUrl(item.coverFileId()), l.quantity(), l.language(), l.unitCents(),
						unitNow, l.marketCents() != null && now.containsKey(l.itemId())));
			}
			return new LedgerTradeView(t.id(), t.day(), t.place(), t.person(), t.note(), t.currency(), t.givenCash(),
					t.receivedCash(), given, received, then[0], then[1], unpriced > 0 ? null : (Long) (then[1] - then[0]), today[0],
					today[1], unpriced > 0 ? null : (Long) (today[1] - today[0]), unpriced, t.inAccounts(), t.source() != null);
		}).toList();
	}

	private void insert(Trade t) {
		jdbc.sql("""
				INSERT INTO ledger_trades (id, user_id, shop_id, traded_on, place, person, note, currency, given_cash_cents,
				                           received_cash_cents, in_accounts, source)
				VALUES (:id, :user, :shop, :day, :place, :person, :note, :currency, :given, :received, :accounts, :source)
				""")
			.param("id", t.id())
			.param("user", t.userId(), Types.OTHER)
			.param("shop", t.shopId(), Types.OTHER)
			.param("day", t.day())
			.param("place", t.place(), Types.VARCHAR)
			.param("person", t.person(), Types.VARCHAR)
			.param("note", t.note(), Types.VARCHAR)
			.param("currency", t.currency())
			.param("given", t.givenCash())
			.param("received", t.receivedCash())
			.param("accounts", t.inAccounts())
			.param("source", t.source(), Types.VARCHAR)
			.update();
	}

	private void insertLines(List<Line> lines) {
		int n = 0;
		for (Line l : lines) {
			jdbc.sql("""
					INSERT INTO ledger_trade_lines (id, trade_id, side, position, item_id, hobby_id, title, quantity, language,
					                                unit_cents, market_cents, market_currency)
					VALUES (:id, :trade, :side, :n, :item, :hobby, :title, :quantity, :language, :unit, :market, :currency)
					""")
				.param("id", l.id())
				.param("trade", l.tradeId())
				.param("side", l.side().name())
				.param("n", n++)
				.param("item", l.itemId(), Types.OTHER)
				.param("hobby", l.hobbyId(), Types.OTHER)
				.param("title", l.title())
				.param("quantity", l.quantity())
				.param("language", l.language(), Types.VARCHAR)
				.param("unit", l.unitCents(), Types.BIGINT)
				.param("market", l.marketCents(), Types.BIGINT)
				.param("currency", l.marketCurrency(), Types.VARCHAR)
				.update();
		}
	}

	private static Trade trade(ResultSet rs, int n) throws SQLException {
		return new Trade(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class), rs.getObject("shop_id", UUID.class),
				rs.getObject("traded_on", LocalDate.class), rs.getString("place"), rs.getString("person"), rs.getString("note"),
				rs.getString("currency"), rs.getLong("given_cash_cents"), rs.getLong("received_cash_cents"),
				rs.getBoolean("in_accounts"), rs.getString("source"));
	}

	private static Line line(ResultSet rs, int n) throws SQLException {
		return new Line(rs.getObject("id", UUID.class), rs.getObject("trade_id", UUID.class),
				TradeSide.valueOf(rs.getString("side")), rs.getObject("item_id", UUID.class),
				rs.getObject("hobby_id", UUID.class), rs.getString("title"), rs.getInt("quantity"), rs.getString("language"),
				rs.getObject("unit_cents", Long.class), rs.getObject("market_cents", Long.class), rs.getString("market_currency"));
	}

}
