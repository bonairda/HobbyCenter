package com.hobbycenter.ledger.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionInsights;
import com.hobbycenter.collection.CollectionInsights.ItemValue;
import com.hobbycenter.collection.CollectionInsights.Owned;
import com.hobbycenter.collection.CollectionInsights.Purchase;
import com.hobbycenter.collection.CollectionTransfers;
import com.hobbycenter.collection.RecordPreferences;
import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.ledger.LedgerBooks;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

/** Lotes comprados y vendidos, y sus cuentas (ADR-197). */
@Service
@Transactional
class LedgerService implements LedgerBooks {

	/** Tope de lotes por cuaderno. */
	static final int MAX_LOTS = 50_000;

	private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

	private static final int RANKING = 3;

	record Lot(UUID id, UUID itemId, UUID hobbyId, String title, int quantity, String currency, Long buyCents,
			LocalDate boughtOn, Long sellCents, long costsCents, LocalDate soldOn, String note, String source,
			UUID purchaseId) {

		Long profit() {
			return sellCents == null || buyCents == null ? null : sellCents - costsCents - buyCents;
		}

	}

	private static final String COLUMNS = "id, item_id, hobby_id, title, quantity, currency, buy_cents, bought_on, "
			+ "sell_cents, costs_cents, sold_on, note, source, purchase_id";

	private final JdbcClient jdbc;

	private final ItemCatalog items;

	private final HobbyCatalog hobbies;

	private final CollectionInsights collection;

	private final CollectionTransfers transfers;

	private final Clock clock;

	private final RecordPreferences preferences;

	LedgerService(JdbcClient jdbc, ItemCatalog items, HobbyCatalog hobbies, CollectionInsights collection,
			CollectionTransfers transfers, Clock clock, RecordPreferences preferences) {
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
		f.hobby(hobbyId(q.hobby()));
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
		long total = f.query("SELECT count(*)", "").query(Long.class).single();
		List<Lot> lots = f.query("SELECT " + COLUMNS,
				"ORDER BY coalesce(sold_on, bought_on) DESC NULLS LAST, created_at DESC, id LIMIT " + size + " OFFSET "
						+ (long) page * size)
			.query(LedgerService::lot)
			.list();
		return new PageResponse<>(views(lots), page, size, total, (int) Math.ceilDiv(total, size));
	}

	@Override
	@Transactional(readOnly = true)
	public LedgerStatsView stats(Owner owner, String hobby, Integer year, String currency) {
		LocalDate today = LocalDate.now(clock);
		Filter all = new Filter(owner);
		all.hobby(hobbyId(hobby));
		List<String> currencies = all.query("SELECT currency", "GROUP BY currency ORDER BY count(*) DESC, currency")
			.query(String.class)
			.list();
		String main = currency != null && currencies.contains(currency) ? currency
				: currencies.isEmpty() ? "EUR" : currencies.getFirst();
		all.and("currency = :currency", "currency", main);
		List<Integer> years = all.query(
				"SELECT DISTINCT y FROM (SELECT unnest(ARRAY[extract(year FROM bought_on), extract(year FROM sold_on)])::int AS y",
				") t WHERE y IS NOT NULL ORDER BY y DESC")
			.query(Integer.class)
			.list();
		LocalDate from = year == null ? LocalDate.of(1900, 1, 1) : LocalDate.of(year, 1, 1);
		LocalDate to = year == null ? LocalDate.of(9999, 12, 31) : LocalDate.of(year, 12, 31);

		record Totals(long spent, long income, long profit, long cost, int units, int won, int lost, int unknown) {
		}
		Totals t = all.query("""
				SELECT coalesce(sum(buy_cents) FILTER (WHERE bought_on BETWEEN :from AND :to), 0)::bigint AS spent,
				       coalesce(sum(sell_cents - costs_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS income,
				       coalesce(sum(sell_cents - costs_cents - buy_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS profit,
				       coalesce(sum(buy_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS cost,
				       coalesce(sum(quantity) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::int AS units,
				       (count(*) FILTER (WHERE sold_on BETWEEN :from AND :to AND sell_cents - costs_cents > buy_cents))::int AS won,
				       (count(*) FILTER (WHERE sold_on BETWEEN :from AND :to AND sell_cents - costs_cents < buy_cents))::int AS lost,
				       (count(*) FILTER (WHERE sold_on BETWEEN :from AND :to AND buy_cents IS NULL))::int AS unknown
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
		for (Lot l : open) {
			Long value = valueOf(l, values);
			if (value != null && l.buyCents() != null) {
				openValue += value;
				openValuedCost += l.buyCents();
			}
		}
		return new LedgerStatsView(main, currencies, years, t.spent(), t.income(), t.profit(), t.cost(), t.units(), t.won(),
				t.lost(), t.unknown(), open.stream().mapToInt(Lot::quantity).sum(),
				open.stream().map(Lot::buyCents).filter(Objects::nonNull).mapToLong(Long::longValue).sum(), openValue,
				openValuedCost, months, ranking(all, from, to, true), ranking(all, from, to, false));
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
		f.hobby(hobbyId(hobby));
		String main = currency != null && CURRENCY.matcher(currency).matches() ? currency
				: f.query("SELECT currency", "GROUP BY currency ORDER BY count(*) DESC, currency LIMIT 1")
					.query(String.class)
					.optional()
					.orElse("EUR");
		f.and("currency = :currency", "currency", main);
		f.params.put("from", first);
		f.params.put("to", last);
		record Totals(long bought, int boughtUnits, long sold, int soldUnits, long costs, long profit) {
		}
		Totals t = f.query("""
				SELECT coalesce(sum(buy_cents) FILTER (WHERE bought_on BETWEEN :from AND :to), 0)::bigint AS bought,
				       coalesce(sum(quantity) FILTER (WHERE bought_on BETWEEN :from AND :to), 0)::int AS bought_units,
				       coalesce(sum(sell_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS sold,
				       coalesce(sum(quantity) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::int AS sold_units,
				       coalesce(sum(costs_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS costs,
				       coalesce(sum(sell_cents - costs_cents - buy_cents) FILTER (WHERE sold_on BETWEEN :from AND :to), 0)::bigint AS profit
				""", "").query(Totals.class).single();
		List<LedgerMoveView> moves = f.query("""
				SELECT m.kind, m.day, l.title, l.quantity, m.cents, m.costs, m.profit FROM (SELECT *""", """
				) l CROSS JOIN LATERAL (VALUES
				  ('BUY', l.bought_on, l.buy_cents, 0::bigint, NULL::bigint),
				  ('SELL', l.sold_on, l.sell_cents, l.costs_cents, l.sell_cents - l.costs_cents - l.buy_cents)
				) m (kind, day, cents, costs, profit)
				WHERE m.day BETWEEN :from AND :to ORDER BY m.day DESC, l.created_at DESC, l.id, m.kind LIMIT 1000""")
			.query((rs, n) -> new LedgerMoveView(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getString(3),
					rs.getInt(4), rs.getObject(5, Long.class), rs.getLong(6), rs.getObject(7, Long.class)))
			.list();
		return new LedgerReportView(first, last, main, t.bought(), t.boughtUnits(), t.sold(), t.soldUnits(), t.costs(),
				t.profit(), t.sold() - t.costs() - t.bought(), moves);
	}

	private List<LedgerLotView> ranking(Filter all, LocalDate from, LocalDate to, boolean best) {
		return views(all.query("SELECT " + COLUMNS, "AND sold_on BETWEEN :from AND :to AND sell_cents - costs_cents "
				+ (best ? ">" : "<") + " buy_cents ORDER BY sell_cents - costs_cents - buy_cents " + (best ? "DESC" : "ASC")
				+ ", id LIMIT " + RANKING)
			.param("from", from)
			.param("to", to)
			.query(LedgerService::lot)
			.list());
	}

	// --- Apuntar ---------------------------------------------------------------------------------

	@Override
	public LedgerLotView add(Owner owner, LedgerLotRequest r) {
		if (count(owner) >= MAX_LOTS) {
			throw ApiException.unprocessable("limit-reached", "Too many entries");
		}
		Lot lot = fromRequest(owner, Ids.newId(), r, null);
		insert(owner, lot);
		if (Boolean.TRUE.equals(r.updateCollection())) {
			updateCollection(owner, lot, r.language());
		}
		return view(lot);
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
					r.currency(), l.buyCents(), r.boughtOn(), null, null, null, r.note(), null, null), null);
			Lot lot = new Lot(x.id(), x.itemId(), x.hobbyId(), x.title(), x.quantity(), x.currency(), x.buyCents(), x.boughtOn(),
					null, 0, null, x.note(), null, purchase);
			insert(owner, lot);
			lots.add(lot);
			if (Boolean.TRUE.equals(r.updateCollection())) {
				updateCollection(owner, lot, l.language());
			}
		}
		return views(lots);
	}

	private void updateCollection(Owner owner, Lot lot, String language) {
		if (owner.userId() == null || lot.itemId() == null) {
			return;
		}
		String lang = language == null || language.isBlank() ? null : language.toUpperCase(Locale.ROOT);
		if (lang != null && !RecordPreferences.CARD_LANGUAGES.contains(lang)) {
			throw ApiException.badRequest("validation", "language: one of " + RecordPreferences.CARD_LANGUAGES);
		}
		if (lot.soldOn() != null) {
			transfers.giveAway(owner.userId(), lot.itemId(), lot.quantity(), lang);
		}
		else {
			transfers.receive(owner.userId(), lot.itemId(), lot.quantity(), lang,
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
		Lot sold = split(owner, lot, n, r.sellCents(), r.costsCents() == null ? 0 : r.costsCents(), day, lot.source());
		if (Boolean.TRUE.equals(r.updateCollection()) && owner.userId() != null && lot.itemId() != null) {
			transfers.giveAway(owner.userId(), lot.itemId(), n);
		}
		return view(sold);
	}

	@Override
	public LedgerLotView reopen(Owner owner, UUID id) {
		Lot l = lock(owner, id);
		Lot open = new Lot(l.id(), l.itemId(), l.hobbyId(), l.title(), l.quantity(), l.currency(), l.buyCents(),
				l.boughtOn(), null, 0, null, l.note(), l.source(), l.purchaseId());
		save(open);
		return view(open);
	}

	@Override
	public void delete(Owner owner, UUID id) {
		lock(owner, id);
		jdbc.sql("DELETE FROM ledger_lots WHERE id = :id").param("id", id).update();
	}

	/** Trae de la colección lo que tiene precio de compra y aún no está en el cuaderno. */
	int fromCollection(UUID userId) {
		Owner owner = Owner.user(userId);
		Set<UUID> known = new HashSet<>(
				jdbc.sql("SELECT DISTINCT item_id FROM ledger_lots WHERE user_id = :u AND item_id IS NOT NULL")
					.param("u", userId)
					.query(UUID.class)
					.list());
		List<Purchase> news = collection.purchases(userId, null).stream().filter(p -> !known.contains(p.itemId())).toList();
		Map<UUID, ItemSummary> summaries = items.find(news.stream().map(Purchase::itemId).toList());
		long room = MAX_LOTS - count(owner);
		int added = 0;
		for (Purchase p : news) {
			ItemSummary item = summaries.get(p.itemId());
			if (item == null || added >= room) {
				continue;
			}
			insert(owner, new Lot(Ids.newId(), item.id(), item.hobbyId(), title(item), p.quantity(), p.currency(),
					p.unitCents() * p.quantity(), p.day(), null, 0, null, null, null, null));
			added++;
		}
		return added;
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
		for (LedgerSaleLine l : r.lines()) {
			ItemSummary item = summaries.get(l.itemId());
			recordSale(owner, l.itemId(), item.hobbyId(), title(item), units(l), l.sellCents(), currency, day, null);
			String lang = l.language() == null || l.language().isBlank() ? null : l.language().toUpperCase(Locale.ROOT);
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
		if (recorded(owner, source)) {
			return;
		}
		int left = quantity;
		long money = totalCents;
		List<Lot> open = itemId == null ? List.of() : new Filter(owner).with("item_id = :item", "item", itemId)
			.with("currency = :c", "c", currency)
			.with("(bought_on IS NULL OR bought_on <= :day)", "day", day)
			.query("SELECT " + COLUMNS, "AND sold_on IS NULL ORDER BY bought_on NULLS FIRST, created_at, id FOR UPDATE")
			.query(LedgerService::lot)
			.list();
		for (Lot l : open) {
			if (left == 0) {
				break;
			}
			int n = Math.min(left, l.quantity());
			long share = share(money, n, left);
			split(owner, l, n, share, 0, day, source);
			left -= n;
			money -= share;
		}
		if (left == 0) {
			return;
		}
		// Lo que no estaba apuntado: lo que costó según la colección, si se sabe
		Purchase paid = owner.userId() == null || itemId == null ? null
				: collection.purchases(owner.userId(), itemId).stream()
					.filter(p -> p.currency().equals(currency) && !p.day().isAfter(day))
					.findFirst()
					.orElse(null);
		insert(owner, new Lot(Ids.newId(), itemId, hobbyOf(hobbyId, itemId), cut(title), left, currency,
				paid == null ? null : paid.unitCents() * left, paid == null ? null : paid.day(), money, 0, day, null, source,
				null));
	}

	@Override
	public void recordPurchase(Owner owner, UUID itemId, UUID hobbyId, String title, int quantity, long totalCents,
			String currency, LocalDate day, String source) {
		if (!recorded(owner, source)) {
			insert(owner, new Lot(Ids.newId(), itemId, hobbyOf(hobbyId, itemId), cut(title), quantity, currency, totalCents, day, null, 0, null,
					null, source, null));
		}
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
	private Lot split(Owner owner, Lot l, int n, long sellCents, long costs, LocalDate day, String source) {
		if (n == l.quantity()) {
			Lot sold = new Lot(l.id(), l.itemId(), l.hobbyId(), l.title(), n, l.currency(), l.buyCents(), l.boughtOn(),
					sellCents, costs, day, l.note(), source, l.purchaseId());
			save(sold);
			return sold;
		}
		Long cost = l.buyCents() == null ? null : share(l.buyCents(), n, l.quantity());
		save(new Lot(l.id(), l.itemId(), l.hobbyId(), l.title(), l.quantity() - n, l.currency(),
				cost == null ? null : l.buyCents() - cost, l.boughtOn(), null, 0, null, l.note(), l.source(), l.purchaseId()));
		Lot sold = new Lot(Ids.newId(), l.itemId(), l.hobbyId(), l.title(), n, l.currency(), cost, l.boughtOn(), sellCents,
				costs, day, l.note(), source, l.purchaseId());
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
		return new Lot(id, r.itemId(), item != null ? item.hobbyId() : hobbyId(r.hobby()), cut(title),
				r.quantity() == null ? 1 : r.quantity(), currency, r.buyCents(), bought, r.sellCents(),
				r.sellCents() == null || r.costsCents() == null ? 0 : r.costsCents(), sold,
				r.note() == null || r.note().isBlank() ? null : r.note().strip(), before == null ? null : before.source(),
				before == null ? null : before.purchaseId());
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
				                         bought_on, sell_cents, costs_cents, sold_on, note, source, purchase_id)
				VALUES (:id, :user, :shop, :item, :hobby, :title, :quantity, :currency, :buy, :bought, :sell, :costs, :sold,
				        :note, :source, :purchase)
				"""), l).param("purchase", l.purchaseId(), Types.OTHER).param("user", owner.userId(), Types.OTHER).param("shop", owner.shopId(), Types.OTHER).update();
	}

	private void save(Lot l) {
		bind(jdbc.sql("""
				UPDATE ledger_lots SET item_id = :item, hobby_id = :hobby, title = :title, quantity = :quantity,
				       currency = :currency, buy_cents = :buy, bought_on = :bought, sell_cents = :sell, costs_cents = :costs,
				       sold_on = :sold, note = :note, source = :source, updated_at = now()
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
			.param("source", l.source(), Types.VARCHAR);
	}

	private static Lot lot(ResultSet rs, int n) throws SQLException {
		return new Lot(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
				rs.getObject("hobby_id", UUID.class), rs.getString("title"), rs.getInt("quantity"), rs.getString("currency"),
				rs.getObject("buy_cents", Long.class), rs.getObject("bought_on", LocalDate.class),
				rs.getObject("sell_cents", Long.class), rs.getLong("costs_cents"), rs.getObject("sold_on", LocalDate.class),
				rs.getString("note"), rs.getString("source"), rs.getObject("purchase_id", UUID.class));
	}

	private LedgerLotView view(Lot lot) {
		return views(List.of(lot)).getFirst();
	}

	private List<LedgerLotView> views(List<Lot> lots) {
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
					l.soldOn() == null ? valueOf(l, values) : null, l.source() != null, l.purchaseId());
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

		void hobby(UUID hobbyId) {
			if (hobbyId != null) {
				and("hobby_id = :hobby", "hobby", hobbyId);
			}
		}

		JdbcClient.StatementSpec query(String select, String tail) {
			return jdbc.sql(select + " FROM ledger_lots WHERE " + where + " " + tail).params(params);
		}

	}

}
