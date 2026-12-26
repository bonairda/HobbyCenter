package com.hobbycenter.collection.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.collection.PriceWatch;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.integration.LivePrices;
import com.hobbycenter.shared.cluster.ClusterLock;

/**
 * Cada noche, los precios de lo que alguien tiene en su colección y el valor del día de cada persona,
 * aunque nadie entre (ADR-181). Se mira cada hora y solo se hace lo que falta desde las 3:00 UTC: si el
 * servidor estaba apagado a esa hora, se hace al encenderlo.
 */
@Component
class DailyValues {

	private static final Logger log = LoggerFactory.getLogger(DailyValues.class);

	private static final LocalTime HOUR = LocalTime.of(3, 0);

	private final UserItemRepository userItems;

	private final ValuationService valuation;

	private final LivePrices prices;

	private final ItemCatalog catalog;

	private final Clock clock;

	private final List<PriceWatch> watches;

	private final CopyService copies;

	private final WishlistAlertService alerts;

	DailyValues(UserItemRepository userItems, ValuationService valuation, LivePrices prices, ItemCatalog catalog,
			Clock clock, List<PriceWatch> watches, CopyService copies, WishlistAlertService alerts) {
		this.alerts = alerts;
		this.copies = copies;
		this.watches = watches;
		this.catalog = catalog;
		this.userItems = userItems;
		this.valuation = valuation;
		this.prices = prices;
		this.clock = clock;
	}

	/** En su propio hilo: pedir miles de cartas tarda y no puede parar las demás tareas programadas. */
	@Scheduled(cron = "${hobbycenter.collection.daily-values-cron:0 10 * * * *}", zone = "UTC")
	void tick() {
		Thread.ofVirtual().name("daily-values").start(() -> {
			try {
				ClusterLock.exclusively("collection.daily-values", Duration.ofHours(6), this::run);
			}
			catch (RuntimeException ex) {
				log.warn("Daily collection values failed", ex);
			}
		});
	}

	void run() {
		Set<UUID> items = new java.util.LinkedHashSet<>(userItems.collectedItems());
		// Lo que se cambió y ya no se tiene: hay que saber cómo va su precio (ADR-203)
		watches.forEach(w -> items.addAll(w.watchedItems()));
		// Lo que vale céntimos no se enseña (ADR-187): basta con mirarlo una vez por semana
		Set<UUID> cheap = catalog.cheap(items);
		int changed = prices.refresh(items.stream().filter(i -> !cheap.contains(i)).toList(), lastNight())
				+ (cheap.isEmpty() ? 0 : prices.refresh(cheap, lastNight().minus(Duration.ofDays(6))));
		recordPrices(items);
		alerts.marketPrices();
		copies.forgetGone();
		// Con precios nuevos se repite la foto de hoy de todos; si no, solo la de quien aún no la tiene
		List<UUID> people = changed > 0 ? userItems.collectors()
				: userItems.collectorsWithoutValue(LocalDate.now(clock));
		int failed = 0;
		for (UUID user : people) {
			try {
				valuation.collectionValue(user, userItems.findByUser(user), true);
			}
			catch (RuntimeException ex) {
				failed++;
				log.warn("Collection value of {} not recorded", user, ex);
			}
		}
		if (changed > 0 || failed > 0) {
			log.info("Daily collection values: {} prices changed, {} people, {} failed", changed, people.size(), failed);
		}
	}

	/** Lo que vale cada item, para saber cuánto sube o baja (ADR-194); a trozos: son miles. */
	private void recordPrices(Collection<UUID> items) {
		List<UUID> all = List.copyOf(items);
		for (int from = 0; from < all.size(); from += 500) {
			try {
				valuation.recordPrices(all.subList(from, Math.min(all.size(), from + 500)));
			}
			catch (RuntimeException ex) {
				log.warn("Item prices not recorded", ex);
			}
		}
	}

	/** Las últimas 3:00 UTC que han pasado. */
	private Instant lastNight() {
		ZonedDateTime now = clock.instant().atZone(ZoneOffset.UTC);
		ZonedDateTime today = now.with(HOUR);
		return (today.isAfter(now) ? today.minusDays(1) : today).toInstant();
	}

}
