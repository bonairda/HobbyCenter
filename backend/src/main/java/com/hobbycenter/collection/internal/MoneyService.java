package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.collection.internal.ValuationService.DayValue;
import com.hobbycenter.collection.internal.ValuationService.Estimate;
import com.hobbycenter.collection.internal.ValuationService.ItemPrice;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.shared.i18n.I18n;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Gastos y valor de una persona por semanas, meses o años (ADR-194). El gasto sale del precio de
 * compra de lo que tiene, en su fecha de compra (o de alta). El periodo en curso se compara con el
 * mismo tramo del anterior: a día 5, con los primeros 5 días del mes pasado, no con el mes entero.
 * Solo se suma la moneda más usada, sin conversiones.
 */
@Service
class MoneyService {

	enum Period {

		WEEK, MONTH, YEAR;

		LocalDate start(LocalDate day) {
			return switch (this) {
				case WEEK -> day.with(DayOfWeek.MONDAY);
				case MONTH -> day.withDayOfMonth(1);
				case YEAR -> day.withDayOfYear(1);
			};
		}

		LocalDate plus(LocalDate start, int n) {
			return switch (this) {
				case WEEK -> start.plusWeeks(n);
				case MONTH -> start.plusMonths(n);
				case YEAR -> start.plusYears(n);
			};
		}

	}

	/** @param valueCents lo que valía al acabar el periodo (null si esos días no se apuntó) */
	record MoneyPeriodView(@Schema(requiredMode = REQUIRED) LocalDate start,
			@Schema(requiredMode = REQUIRED) long spentCents, @Schema(requiredMode = REQUIRED) int items,
			Long valueCents) {
	}

	record MoneyHobbyView(@Schema(requiredMode = REQUIRED) String slug, @Schema(requiredMode = REQUIRED) String name,
			String color, @Schema(requiredMode = REQUIRED) long spentCents,
			@Schema(requiredMode = REQUIRED) long previousCents) {
	}

	record MoneyPurchaseView(@Schema(requiredMode = REQUIRED) CollectionItemRef item,
			@Schema(requiredMode = REQUIRED) LocalDate day, @Schema(requiredMode = REQUIRED) int quantity,
			@Schema(requiredMode = REQUIRED) long cents) {
	}

	/** Un item cuyo precio ha cambiado en el periodo; los importes, de una unidad. */
	record MoneyMoverView(@Schema(requiredMode = REQUIRED) CollectionItemRef item,
			@Schema(requiredMode = REQUIRED) int quantity, @Schema(requiredMode = REQUIRED) long beforeCents,
			@Schema(requiredMode = REQUIRED) long nowCents) {
	}

	/**
	 * @param start comienzo del periodo que se mira; {@code current}: es el de ahora
	 * @param previousCents lo gastado en el anterior (si es el de ahora, en su mismo tramo)
	 * @param yearAgoCents lo gastado en las mismas fechas de hace un año (null mirando años)
	 * @param averageCents media de los periodos ya acabados, desde la primera compra
	 * @param valueChangeCents cuánto ha cambiado el valor en el periodo (null si no hay con qué comparar)
	 * @param comparedPaidCents lo pagado por lo que tiene precio de compra y valor; {@code comparedValueCents}:
	 * lo que vale eso mismo
	 * @param unpriced items sin precio de compra; {@code otherCurrencies}: compras en otra moneda, sin sumar
	 * @param owned hobbies (slug) en los que tiene algo, para elegir
	 * @param pricesSince desde cuándo se apuntan los precios (null: aún no)
	 */
	record CollectionMoneyView(@Schema(requiredMode = REQUIRED) String currency,
			@Schema(requiredMode = REQUIRED) Period period, @Schema(requiredMode = REQUIRED) LocalDate start,
			@Schema(requiredMode = REQUIRED) boolean current, @Schema(requiredMode = REQUIRED) long spentCents,
			@Schema(requiredMode = REQUIRED) long previousCents, Long yearAgoCents, Long averageCents,
			@Schema(requiredMode = REQUIRED) long totalPaidCents, @Schema(requiredMode = REQUIRED) long valueCents,
			Long valueChangeCents, @Schema(requiredMode = REQUIRED) long comparedPaidCents,
			@Schema(requiredMode = REQUIRED) long comparedValueCents,
			@Schema(requiredMode = REQUIRED) List<MoneyPeriodView> periods,
			@Schema(requiredMode = REQUIRED) List<MoneyHobbyView> hobbies,
			@Schema(requiredMode = REQUIRED) List<MoneyPurchaseView> purchases,
			@Schema(requiredMode = REQUIRED) List<MoneyMoverView> up,
			@Schema(requiredMode = REQUIRED) List<MoneyMoverView> down, @Schema(requiredMode = REQUIRED) int unpriced,
			@Schema(requiredMode = REQUIRED) int otherCurrencies, LocalDate pricesSince,
			@Schema(requiredMode = REQUIRED) List<String> owned) {
	}

	private record Purchase(UserItem row, LocalDate day, long cents) {
	}

	private record Moved(UserItem row, long before, long now) {

		long diff() {
			return (now - before) * row.getQuantity();
		}

	}

	private static final int BARS = 12;

	private static final int MAX_YEARS = 10;

	private final UserItemRepository userItems;

	private final ValuationService valuation;

	private final HobbyRules rules;

	private final ItemRefs refs;

	private final Clock clock;

	private final com.hobbycenter.content.ItemCatalog catalog;

	MoneyService(UserItemRepository userItems, ValuationService valuation, HobbyRules rules, ItemRefs refs, Clock clock,
			com.hobbycenter.content.ItemCatalog catalog) {
		this.catalog = catalog;
		this.userItems = userItems;
		this.valuation = valuation;
		this.rules = rules;
		this.refs = refs;
		this.clock = clock;
	}

	/**
	 * @param hobbyId null = todos los hobbies
	 * @param part categoría del hobby (ADR-245); null = todo el hobby
	 * @param at un día del periodo que se mira (null = el de ahora)
	 */
	@Transactional(readOnly = true)
	CollectionMoneyView of(UUID userId, UUID hobbyId, String part, Period period, LocalDate at) {
		LocalDate today = LocalDate.now(clock);
		HobbyRules.Visibility vis = rules.visibility();
		List<UserItem> all = userItems.findByUser(userId).stream().filter(vis::inCollection).toList();
		List<UserItem> inHobby = all.stream().filter(u -> hobbyId == null || u.getHobbyId().equals(hobbyId)).toList();
		java.util.Set<UUID> inPart = part == null || hobbyId == null ? null
				: catalog.inPart(inHobby.stream().map(UserItem::getItemId).toList(), hobbyId, part);
		List<UserItem> owned = inPart == null ? inHobby
				: inHobby.stream().filter(u -> inPart.contains(u.getItemId())).toList();

		Map<UUID, UUID> editions = new HashMap<>();
		owned.forEach(u -> editions.put(u.getItemId(), u.getEditionId()));
		Map<UUID, Estimate> estimates = valuation.estimates(editions);

		List<UserItem> paid = owned.stream().filter(u -> u.getPurchasePriceCents() != null).toList();
		String currency = paid.stream()
			.collect(Collectors.groupingBy(MoneyService::currency, Collectors.counting()))
			.entrySet()
			.stream()
			.max(Map.Entry.comparingByValue())
			.map(Map.Entry::getKey)
			.orElseGet(() -> ValuationService.mainCurrency(estimates.values()));
		List<Purchase> purchases = paid.stream()
			.filter(u -> currency(u).equals(currency))
			.map(u -> new Purchase(u, day(u), u.getPurchasePriceCents() * u.getQuantity()))
			.toList();

		LocalDate now = period.start(today);
		LocalDate first = firstBar(period, now, purchases);
		LocalDate chosen = at == null || at.isAfter(today) ? now : period.start(at);
		if (chosen.isBefore(first)) {
			chosen = first;
		}
		boolean current = chosen.equals(now);

		long value = 0;
		long comparedPaid = 0;
		long comparedValue = 0;
		Map<UUID, List<Long>> copies = valuation.copyValues(userId, currency);
		for (UserItem u : owned) {
			Estimate e = estimates.get(u.getItemId());
			boolean known = e != null && e.currency().equals(currency);
			List<Long> own = copies.getOrDefault(u.getItemId(), List.of()).stream().limit(u.getQuantity()).toList();
			if (!known && own.isEmpty()) {
				continue;
			}
			long worth = sumOf(own) + (known ? e.valueCents() * (u.getQuantity() - own.size()) : 0);
			value += worth;
			if (u.getPurchasePriceCents() != null && currency(u).equals(currency)) {
				comparedPaid += u.getPurchasePriceCents() * u.getQuantity();
				comparedValue += worth;
			}
		}

		Map<UUID, List<ItemPrice>> prices = valuation.priceDays(editions.keySet());
		List<DayValue> days = inPart == null ? valuation.valueDays(userId, hobbyId, currency, period.plus(first, -1))
				: rebuilt(owned, prices, currency, period, first, now);
		List<MoneyPeriodView> periods = new ArrayList<>();
		for (LocalDate s = first; !s.isAfter(now); s = period.plus(s, 1)) {
			LocalDate until = period.plus(s, 1);
			List<Purchase> in = between(purchases, s, until);
			Long worth = s.equals(now) && value > 0 ? Long.valueOf(value) : last(days, s, until);
			periods.add(new MoneyPeriodView(s, sum(in), in.stream().mapToInt(p -> p.row().getQuantity()).sum(), worth));
		}

		LocalDate end = period.plus(chosen, 1);
		LocalDate previous = period.plus(chosen, -1);
		// Con el periodo a medias se compara el mismo tramo
		long elapsed = current ? ChronoUnit.DAYS.between(chosen, today) + 1 : Long.MAX_VALUE;
		List<Purchase> chosenOnes = between(purchases, chosen, end);
		List<Purchase> previousOnes = stretch(purchases, previous, chosen, elapsed);
		Long yearAgo = null;
		if (period != Period.YEAR) {
			LocalDate s = period == Period.WEEK ? chosen.minusWeeks(52) : chosen.minusYears(1);
			yearAgo = sum(stretch(purchases, s, period.plus(s, 1), elapsed));
		}

		Long worthNow = worth(periods, chosen);
		Long worthBefore = last(days, previous, chosen);
		List<Moved> moved = movers(owned, estimates, prices, currency, chosen, end, current);
		List<Moved> up = moved.stream()
			.filter(m -> m.diff() > 0)
			.sorted(Comparator.comparingLong(Moved::diff).reversed())
			.limit(5)
			.toList();
		List<Moved> down = moved.stream()
			.filter(m -> m.diff() < 0)
			.sorted(Comparator.comparingLong(Moved::diff))
			.limit(5)
			.toList();
		List<Purchase> top = chosenOnes.stream()
			.sorted(Comparator.comparingLong(Purchase::cents).reversed())
			.limit(8)
			.toList();

		List<UUID> shown = new ArrayList<>();
		up.forEach(m -> shown.add(m.row().getItemId()));
		down.forEach(m -> shown.add(m.row().getItemId()));
		top.forEach(p -> shown.add(p.row().getItemId()));
		Map<UUID, ItemSummary> items = refs.summaries(shown);

		return new CollectionMoneyView(currency, period, chosen, current, sum(chosenOnes), sum(previousOnes), yearAgo,
				average(periods), sum(purchases), value,
				worthNow == null || worthBefore == null ? null : worthNow - worthBefore, comparedPaid, comparedValue,
				periods, hobbyId == null ? byHobby(chosenOnes, previousOnes) : List.of(),
				top.stream()
					.filter(p -> items.containsKey(p.row().getItemId()))
					.map(p -> new MoneyPurchaseView(refs.ref(items.get(p.row().getItemId())), p.day(),
							p.row().getQuantity(), p.cents()))
					.toList(),
				views(up, items), views(down, items), owned.size() - paid.size(), paid.size() - purchases.size(),
				prices.values().stream().map(l -> l.getFirst().day()).min(Comparator.naturalOrder()).orElse(null),
				rules.activeHobbies()
					.stream()
					.filter(h -> all.stream().anyMatch(u -> u.getHobbyId().equals(h.id())))
					.map(h -> h.slug())
					.toList());
	}

	private static long sumOf(List<Long> cents) {
		return cents.stream().mapToLong(Long::longValue).sum();
	}

	/**
	 * Lo que valía al acabar cada periodo. De una categoría no se apunta cada noche: se saca de los precios
	 * guardados de lo que ya se tenía ese día.
	 */
	private static List<DayValue> rebuilt(List<UserItem> owned, Map<UUID, List<ItemPrice>> prices, String currency,
			Period period, LocalDate first, LocalDate now) {
		List<DayValue> out = new ArrayList<>();
		for (LocalDate s = first; !s.isAfter(now); s = period.plus(s, 1)) {
			LocalDate end = s;
			long sum = 0;
			for (UserItem u : owned) {
				if (day(u).isBefore(end)) {
					sum += u.getQuantity() * prices.getOrDefault(u.getItemId(), List.of())
						.stream()
						.filter(p -> p.currency().equals(currency) && p.day().isBefore(end))
						.reduce((a, b) -> b)
						.map(ItemPrice::cents)
						.orElse(0L);
				}
			}
			if (sum > 0) {
				out.add(new DayValue(end.minusDays(1), sum));
			}
		}
		return out;
	}

	private static List<Moved> movers(List<UserItem> owned, Map<UUID, Estimate> estimates,
			Map<UUID, List<ItemPrice>> prices, String currency, LocalDate start, LocalDate end, boolean current) {
		List<Moved> out = new ArrayList<>();
		for (UserItem u : owned) {
			List<ItemPrice> known = prices.getOrDefault(u.getItemId(), List.of())
				.stream()
				.filter(p -> p.currency().equals(currency) && p.day().isBefore(end))
				.toList();
			if (known.isEmpty()) {
				continue;
			}
			// El precio con el que empezó el periodo o, si entonces no se apuntaba, el primero de dentro
			long before = known.stream()
				.filter(p -> p.day().isBefore(start))
				.reduce((a, b) -> b)
				.orElse(known.getFirst())
				.cents();
			Estimate e = estimates.get(u.getItemId());
			// Una edición con precio propio no se puede comparar con el del item
			long now = current && e != null && e.editionId() == null && e.currency().equals(currency) ? e.valueCents()
					: known.getLast().cents();
			if (now != before) {
				out.add(new Moved(u, before, now));
			}
		}
		return out;
	}

	private List<MoneyMoverView> views(List<Moved> moved, Map<UUID, ItemSummary> items) {
		return moved.stream()
			.filter(m -> items.containsKey(m.row().getItemId()))
			.map(m -> new MoneyMoverView(refs.ref(items.get(m.row().getItemId())), m.row().getQuantity(), m.before(),
					m.now()))
			.toList();
	}

	private List<MoneyHobbyView> byHobby(List<Purchase> now, List<Purchase> before) {
		Map<UUID, Long> previous = before.stream()
			.collect(Collectors.groupingBy(p -> p.row().getHobbyId(), Collectors.summingLong(Purchase::cents)));
		Map<UUID, Long> spent = now.stream()
			.collect(Collectors.groupingBy(p -> p.row().getHobbyId(), Collectors.summingLong(Purchase::cents)));
		return rules.activeHobbies()
			.stream()
			.filter(h -> spent.containsKey(h.id()) || previous.containsKey(h.id()))
			.map(h -> new MoneyHobbyView(h.slug(), I18n.resolve(h.name()), h.color(), spent.getOrDefault(h.id(), 0L),
					previous.getOrDefault(h.id(), 0L)))
			.sorted(Comparator.comparingLong(MoneyHobbyView::spentCents).reversed())
			.toList();
	}

	/** Doce semanas o meses; los años, desde la primera compra (al menos tres y como mucho diez). */
	private static LocalDate firstBar(Period period, LocalDate now, List<Purchase> purchases) {
		if (period != Period.YEAR) {
			return period.plus(now, 1 - BARS);
		}
		LocalDate oldest = purchases.stream().map(Purchase::day).min(Comparator.naturalOrder()).orElse(now);
		return now.minusYears(Math.clamp(now.getYear() - oldest.getYear() + 1L, 3, MAX_YEARS) - 1L);
	}

	/** Media de los ya acabados, sin contar los de antes de empezar a comprar; null si no hay ninguno. */
	private static Long average(List<MoneyPeriodView> periods) {
		List<MoneyPeriodView> done = periods.subList(0, periods.size() - 1)
			.stream()
			.dropWhile(p -> p.spentCents() == 0)
			.toList();
		return done.isEmpty() ? null
				: Math.round(done.stream().mapToLong(MoneyPeriodView::spentCents).average().orElse(0));
	}

	private static Long worth(List<MoneyPeriodView> periods, LocalDate start) {
		return periods.stream()
			.filter(p -> p.start().equals(start))
			.map(MoneyPeriodView::valueCents)
			.filter(Objects::nonNull)
			.findFirst()
			.orElse(null);
	}

	private static Long last(List<DayValue> days, LocalDate from, LocalDate to) {
		return days.stream()
			.filter(d -> !d.day().isBefore(from) && d.day().isBefore(to))
			.reduce((a, b) -> b)
			.map(DayValue::valueCents)
			.orElse(null);
	}

	private static List<Purchase> stretch(List<Purchase> all, LocalDate start, LocalDate end, long days) {
		LocalDate to = days == Long.MAX_VALUE || start.plusDays(days).isAfter(end) ? end : start.plusDays(days);
		return between(all, start, to);
	}

	private static List<Purchase> between(List<Purchase> all, LocalDate from, LocalDate to) {
		return all.stream().filter(p -> !p.day().isBefore(from) && p.day().isBefore(to)).toList();
	}

	private static long sum(List<Purchase> list) {
		return list.stream().mapToLong(Purchase::cents).sum();
	}

	private static String currency(UserItem u) {
		return u.getCurrency() == null ? "EUR" : u.getCurrency();
	}

	private static LocalDate day(UserItem u) {
		return u.getAcquiredAt() != null ? u.getAcquiredAt() : u.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate();
	}

}
