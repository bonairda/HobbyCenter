package com.hobbycenter.collection.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.collection.WishlistAlerts;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.shared.cluster.ClusterLock;

/**
 * Aviso del día de lanzamiento (ADR-103): cada mañana, a quien tiene en la lista de deseos algo que
 * sale hoy. Usa las alertas de la lista de deseos (un aviso al día por persona e item, y se puede
 * desactivar por item).
 */
@Component
class ReleaseDayAlerts {

	private static final Logger log = LoggerFactory.getLogger(ReleaseDayAlerts.class);

	private final ItemCatalog items;

	private final ItemRefs refs;

	private final WishlistAlerts alerts;

	private final ReleaseReminderService reminders;

	private final CalendarService calendar;

	private final Clock clock;

	ReleaseDayAlerts(ItemCatalog items, ItemRefs refs, WishlistAlerts alerts, ReleaseReminderService reminders,
			CalendarService calendar, Clock clock) {
		this.calendar = calendar;
		this.reminders = reminders;
		this.items = items;
		this.refs = refs;
		this.alerts = alerts;
		this.clock = clock;
	}

	@Scheduled(cron = "${hobbycenter.collection.release-alerts-cron:0 0 7 * * *}", zone = "UTC")
	void morning() {
		try {
			ClusterLock.exclusively("collection.release-alerts", Duration.ofMinutes(30), () -> {
				int sent = run(LocalDate.now(clock));
				log.info("Release-day alerts: {} sent", sent);
				log.info("Calendar notes: {} reminders sent", calendar.send(LocalDate.now(clock)));
			});
		}
		catch (RuntimeException ex) {
			log.warn("Release-day alerts failed", ex);
		}
	}

	/** @return avisos enviados */
	int run(LocalDate day) {
		int sent = 0;
		for (UUID id : items.releasedOn(day)) {
			ItemSummary item = refs.summaries(java.util.List.of(id)).get(id);
			if (item == null) {
				continue;
			}
			String route = "/h/" + refs.ref(item).hobby() + "/items/" + id;
			sent += alerts.itemAvailable(id, WishlistAlerts.Kind.RELEASED, null, null, null, route, null);
		}
		return sent + reminders.send(day);
	}

}
