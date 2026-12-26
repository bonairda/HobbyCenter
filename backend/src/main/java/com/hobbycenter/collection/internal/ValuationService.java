package com.hobbycenter.collection.internal;

import java.sql.Date;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.ItemPrices.LanguagePrice;
import com.hobbycenter.shared.pricing.ExchangeRates;
import com.hobbycenter.shared.pricing.PriceSource;
import com.hobbycenter.shared.pricing.PriceSource.Kind;
import com.hobbycenter.shared.pricing.PriceSource.PricePoint;

/**
 * Valor estimado de los items y de la colección (ADR-100). Para cada item: la mediana de las
 * ventas cerradas de los últimos 90 días en el mercado y en las tiendas; si no hay (o son menos de 3), el precio de
 * Cardmarket en las cartas que lo traen (ADR-179); y si tampoco, la mediana de lo que se pide ahora. Si la copia es de una edición con al menos 2 precios propios, se usa la de esa
 * edición. Solo se suman importes en la moneda más usada (sin conversiones).
 */
@Service
public class ValuationService {

	static final Duration WINDOW = Duration.ofDays(90);

	static final Duration HISTORY = Duration.ofDays(365);

	static final int MIN_EDITION_SAMPLES = 2;

	/** Con menos ventas propias que estas, manda el precio de mercado si lo hay (ADR-193). */
	static final int MIN_SALES = 3;

	/** Valor estimado de un item. {@code basis}: SALES (ventas), MARKET (Cardmarket) o ASKING (lo que se pide). */
	record Estimate(UUID itemId, UUID editionId, long valueCents, String currency, String basis, int samples) {
	}

	/** Precio mediano de una semana (para la gráfica). */
	record WeekPrice(LocalDate week, long medianCents, int samples, String kind) {
	}

	record History(Estimate estimate, String currency, List<WeekPrice> weeks) {
	}

	/** @param history valor de la colección día a día (los días que se consultó) */
	record CollectionValue(long valueCents, String currency, int valuedItems, int totalItems, long purchaseCents,
			List<DayValue> history) {
	}

	record DayValue(LocalDate day, long valueCents) {
	}

	/** Precio de un item desde ese día (solo se guarda cuando cambia). */
	record ItemPrice(UUID itemId, LocalDate day, String currency, long cents) {
	}

	private final List<PriceSource> sources;

	private final JdbcClient jdbc;

	private final HobbyRules rules;

	private final Clock clock;

	private final ExchangeRates rates;

	private final LanguagePriceBook book;

	ValuationService(List<PriceSource> sources, JdbcClient jdbc, HobbyRules rules, Clock clock, ExchangeRates rates,
			LanguagePriceBook book) {
		this.book = book;
		this.rates = rates;
		this.sources = sources;
		this.jdbc = jdbc;
		this.rules = rules;
		this.clock = clock;
	}

	/** Valor estimado de cada copia (item y edición); los items sin precios no aparecen. */
	@Transactional(readOnly = true)
	Map<UUID, Estimate> estimates(Map<UUID, UUID> editionByItem) {
		if (editionByItem.isEmpty()) {
			return Map.of();
		}
		Instant now = clock.instant();
		Map<UUID, List<PricePoint>> byItem = prices(editionByItem.keySet(), now.minus(WINDOW)).stream()
			.collect(Collectors.groupingBy(PricePoint::itemId));
		Map<UUID, Estimate> out = new HashMap<>();
		byItem.forEach((itemId, points) -> {
			UUID edition = editionByItem.get(itemId);
			List<PricePoint> forEdition = edition == null ? List.of()
					: points.stream().filter(p -> edition.equals(p.editionId())).toList();
			Estimate e = estimate(itemId, forEdition.size() >= MIN_EDITION_SAMPLES ? edition : null,
					forEdition.size() >= MIN_EDITION_SAMPLES ? forEdition : points);
			if (e != null) {
				out.put(itemId, e);
			}
		});
		return out;
	}

	/** Histórico de precio de un item (mediana por semana del último año) y su valor estimado. */
	@Transactional(readOnly = true)
	History history(UUID itemId) {
		Instant now = clock.instant();
		List<PricePoint> points = prices(List.of(itemId), now.minus(HISTORY));
		Estimate estimate = estimate(itemId, null,
				points.stream().filter(p -> !p.at().isBefore(now.minus(WINDOW)) || p.kind() != Kind.SALE).toList());
		String currency = estimate != null ? estimate.currency() : mainCurrency(points);
		Map<LocalDate, List<PricePoint>> byWeek = new TreeMap<>(points.stream()
			.filter(p -> p.kind() == Kind.SALE && Objects.equals(p.currency(), currency))
			.collect(Collectors.groupingBy(p -> p.at().atZone(ZoneOffset.UTC).toLocalDate()
				.with(java.time.DayOfWeek.MONDAY))));
		List<WeekPrice> weeks = new ArrayList<>();
		byWeek.forEach((week, list) -> weeks.add(new WeekPrice(week, median(list), list.size(), "SALE")));
		return new History(estimate, currency, weeks);
	}

	/**
	 * Valor de la colección de una persona (de un hobby o de todos) y su evolución. Apunta la foto de
	 * hoy si aún no estaba (solo para el total de todos los hobbies).
	 */
	@Transactional
	CollectionValue collectionValue(UUID userId, List<UserItem> rows, boolean recordSnapshot) {
		HobbyRules.Visibility vis = rules.visibility();
		List<UserItem> owned = rows.stream().filter(vis::inCollection).toList();
		Worths worths = worths(userId, owned);
		String currency = worths.currency();
		long value = 0;
		int valued = 0;
		long purchase = 0;
		Map<UUID, long[]> byHobby = new HashMap<>();
		for (UserItem u : owned) {
			Long worth = worths.byItem().get(u.getItemId());
			if (worth != null) {
				value += worth;
				valued++;
				long[] sum = byHobby.computeIfAbsent(u.getHobbyId(), k -> new long[2]);
				sum[0] += worth;
				sum[1]++;
			}
			if (u.getPurchasePriceCents() != null && Objects.equals(u.getCurrency() == null ? "EUR" : u.getCurrency(), currency)) {
				purchase += u.getPurchasePriceCents() * u.getQuantity();
			}
		}
		if (recordSnapshot && valued > 0) {
			jdbc.sql("""
					INSERT INTO collection_value_snapshots (user_id, day, currency, value_cents, items)
					VALUES (:u, :d, :c, :v, :n)
					ON CONFLICT (user_id, day, currency) DO UPDATE SET value_cents = :v, items = :n
					""")
				.param("u", userId)
				.param("d", Date.valueOf(LocalDate.now(clock)))
				.param("c", currency)
				.param("v", value)
				.param("n", valued)
				.update();
			byHobby.forEach((hobby, sum) -> jdbc.sql("""
					INSERT INTO collection_value_by_hobby (user_id, hobby_id, day, currency, value_cents, items)
					VALUES (:u, :h, :d, :c, :v, :n)
					ON CONFLICT (user_id, hobby_id, day, currency) DO UPDATE SET value_cents = :v, items = :n
					""")
				.param("u", userId)
				.param("h", hobby)
				.param("d", Date.valueOf(LocalDate.now(clock)))
				.param("c", currency)
				.param("v", sum[0])
				.param("n", sum[1])
				.update());
		}
		List<DayValue> history = valueDays(userId, null, currency, LocalDate.now(clock).minusDays(365));
		return new CollectionValue(value, currency, valued, owned.size(), purchase, history);
	}

	/** Lo que valen todas las copias de cada item; los que no se sabe, no están. */
	record Worths(String currency, Map<UUID, Long> byItem) {
	}

	@Transactional(readOnly = true)
	Worths worths(UUID userId, List<UserItem> owned) {
		Map<UUID, UUID> editions = new HashMap<>();
		owned.forEach(u -> editions.put(u.getItemId(), u.getEditionId()));
		Map<UUID, Estimate> estimates = estimates(editions);
		String currency = mainCurrency(estimates.values());
		Map<UUID, List<LanguagePrice>> noted = owned.stream().allMatch(u -> u.getLanguages().isEmpty()) ? Map.of()
				: book.prices(userId, owned.stream().filter(u -> !u.getLanguages().isEmpty()).map(UserItem::getItemId).toList(),
						estimates)
					.stream()
					.collect(Collectors.groupingBy(LanguagePrice::itemId));
		Map<UUID, List<Long>> ownValues = copyValues(userId, currency);
		Map<String, Double> rate = new HashMap<>();
		Map<UUID, Long> worth = new HashMap<>();
		for (UserItem u : owned) {
			Estimate e = estimates.get(u.getItemId());
			boolean known = e != null && e.currency().equals(currency);
			// Las copias en un idioma con precio, apuntado o estimado, valen eso (ADR-205, ADR-223); las demás, lo de la carta
			long sum = 0;
			int left = u.getQuantity();
			// Una copia con su propio valor (graduada, firmada…) vale eso (ADR-248)
			for (long own : ownValues.getOrDefault(u.getItemId(), List.of()).stream().limit(left).toList()) {
				sum += own;
				left--;
			}
			for (LanguagePrice p : noted.getOrDefault(u.getItemId(), List.of())) {
				int copies = Math.min(left, u.getLanguages().getOrDefault(p.language(), 0));
				Double r = copies == 0 ? null : rate.computeIfAbsent(p.currency(), c -> rates.rate(c, currency));
				if (r != null) {
					sum += Math.round(p.follow(e == null ? null : e.valueCents(), e == null ? null : e.currency()) * r) * copies;
					left -= copies;
				}
			}
			if (known || left < u.getQuantity()) {
				worth.put(u.getItemId(), sum + (known ? e.valueCents() * left : 0));
			}
		}
		return new Worths(currency, worth);
	}

	/** Lo que la persona dice que valen algunas de sus copias, de más a menos, en esa moneda (ADR-248). */
	Map<UUID, List<Long>> copyValues(UUID userId, String currency) {
		Map<UUID, List<Long>> out = new HashMap<>();
		Map<String, Double> rate = new HashMap<>();
		jdbc.sql("""
				SELECT item_id, value_cents, currency FROM item_copies
				WHERE user_id = :u AND value_cents IS NOT NULL ORDER BY value_cents DESC
				""").param("u", userId).query((rs, n) -> {
			Double r = rate.computeIfAbsent(rs.getString(3), c -> rates.rate(c, currency));
			if (r != null) {
				out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(Math.round(rs.getLong(2) * r));
			}
			return null;
		}).list();
		return out;
	}

	/** Valor noche a noche, de todo (hobby null) o de un hobby. */
	@Transactional(readOnly = true)
	List<DayValue> valueDays(UUID userId, UUID hobbyId, String currency, LocalDate since) {
		var query = hobbyId == null ? jdbc.sql("""
				SELECT day, value_cents FROM collection_value_snapshots
				WHERE user_id = :u AND currency = :c AND day >= :since ORDER BY day
				""") : jdbc.sql("""
				SELECT day, value_cents FROM collection_value_by_hobby
				WHERE user_id = :u AND hobby_id = :h AND currency = :c AND day >= :since ORDER BY day
				""").param("h", hobbyId);
		return query.param("u", userId)
			.param("c", currency)
			.param("since", Date.valueOf(since))
			.query((rs, n) -> new DayValue(rs.getDate(1).toLocalDate(), rs.getLong(2)))
			.list();
	}

	/** Apunta lo que valen hoy estos items, si ha cambiado desde la última vez (ADR-194). */
	@Transactional
	int recordPrices(Collection<UUID> itemIds) {
		Map<UUID, UUID> plain = new HashMap<>();
		itemIds.forEach(i -> plain.put(i, null));
		Date today = Date.valueOf(LocalDate.now(clock));
		int saved = 0;
		for (Estimate e : estimates(plain).values()) {
			saved += jdbc.sql("""
					INSERT INTO item_price_days (item_id, day, currency, price_cents)
					SELECT :i, :d, :c, :p
					WHERE NOT EXISTS (
					  SELECT 1 FROM (SELECT currency, price_cents FROM item_price_days
					                 WHERE item_id = :i AND day <= :d ORDER BY day DESC LIMIT 1) last
					  WHERE last.currency = :c AND last.price_cents = :p)
					ON CONFLICT (item_id, day) DO UPDATE SET currency = :c, price_cents = :p
					""")
				.param("i", e.itemId())
				.param("d", today)
				.param("c", e.currency())
				.param("p", e.valueCents())
				.update();
		}
		return saved;
	}

	/** Cambios de precio apuntados de estos items, del más antiguo al más nuevo. */
	@Transactional(readOnly = true)
	Map<UUID, List<ItemPrice>> priceDays(Collection<UUID> itemIds) {
		if (itemIds.isEmpty()) {
			return Map.of();
		}
		return jdbc.sql("SELECT item_id, day, currency, price_cents FROM item_price_days WHERE item_id IN (:ids) ORDER BY day")
			.param("ids", itemIds)
			.query((rs, n) -> new ItemPrice(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getString(3),
					rs.getLong(4)))
			.list()
			.stream()
			.collect(Collectors.groupingBy(ItemPrice::itemId));
	}

	// --- Internos -----------------------------------------------------------------------

	private List<PricePoint> prices(Collection<UUID> itemIds, Instant since) {
		return sources.stream().flatMap(s -> s.prices(itemIds, since).stream()).toList();
	}

	private static Estimate estimate(UUID itemId, UUID editionId, List<PricePoint> points) {
		if (points.isEmpty()) {
			return null;
		}
		String currency = mainCurrency(points);
		for (Kind kind : List.of(Kind.SALE, Kind.MARKET, Kind.ASKING)) {
			List<PricePoint> basis = points.stream()
				.filter(p -> p.kind() == kind && Objects.equals(p.currency(), currency))
				.toList();
			// Una venta suelta entre dos personas no cambia lo que vale una carta
			boolean few = kind == Kind.SALE && basis.size() < MIN_SALES
					&& points.stream().anyMatch(p -> p.kind() == Kind.MARKET);
			if (!basis.isEmpty() && !few) {
				return new Estimate(itemId, editionId, median(basis), currency,
						kind == Kind.SALE ? "SALES" : kind.name(), basis.size());
			}
		}
		return null;
	}

	private static long median(List<PricePoint> points) {
		long[] values = points.stream().mapToLong(PricePoint::priceCents).sorted().toArray();
		int n = values.length;
		return n % 2 == 1 ? values[n / 2] : (values[n / 2 - 1] + values[n / 2]) / 2;
	}

	static String mainCurrency(Collection<? extends Object> things) {
		Map<String, Long> counts = things.stream()
			.map(t -> t instanceof PricePoint p ? p.currency() : t instanceof Estimate e ? e.currency() : null)
			.filter(Objects::nonNull)
			.collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
		return counts.entrySet()
			.stream()
			.max(Map.Entry.<String, Long>comparingByValue().thenComparing(e -> "EUR".equals(e.getKey()) ? 1 : 0))
			.map(Map.Entry::getKey)
			.orElse("EUR");
	}

}
