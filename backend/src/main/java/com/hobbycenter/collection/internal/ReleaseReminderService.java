package com.hobbycenter.collection.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionEvents.WishlistItemAvailable;
import com.hobbycenter.collection.WishlistAlerts.Kind;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.shared.web.ApiException;

/**
 * «Avísame cuando salga» (ADR-178): un recordatorio de un item que todavía no ha salido, sin tener que
 * ponerlo en la lista de deseos. Avisa una vez, el día que sale, y se borra.
 */
@Service
@Transactional
class ReleaseReminderService {

	private final JdbcClient jdbc;

	private final ItemCatalog items;

	private final ItemRefs refs;

	private final WishlistAlertService alerts;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	ReleaseReminderService(JdbcClient jdbc, ItemCatalog items, ItemRefs refs, WishlistAlertService alerts,
			ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.items = items;
		this.refs = refs;
		this.alerts = alerts;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * ¿Todavía no ha salido? Cuenta como salido en cuanto es su día en algún sitio (UTC+14): nadie se
	 * queda sin poder marcarlo por la hora del servidor.
	 */
	static boolean upcoming(ItemSummary item, Clock clock) {
		return item.releaseDate() != null
				&& item.releaseDate().isAfter(LocalDate.now(clock.withZone(ZoneOffset.ofHours(14))));
	}

	void remind(UUID userId, UUID itemId) {
		ItemSummary item = items.find(itemId)
			.filter(ItemSummary::published)
			.orElseThrow(() -> ApiException.notFound("Item"));
		if (!upcoming(item, clock)) {
			throw ApiException.unprocessable("item-already-released", "The item is already out");
		}
		jdbc.sql("""
				INSERT INTO release_reminders (user_id, item_id, created_at) VALUES (:u, :i, :now)
				ON CONFLICT (user_id, item_id) DO NOTHING
				""")
			.param("u", userId)
			.param("i", itemId)
			.param("now", Timestamp.from(clock.instant()))
			.update();
	}

	void forget(UUID userId, UUID itemId) {
		jdbc.sql("DELETE FROM release_reminders WHERE user_id = :u AND item_id = :i")
			.param("u", userId)
			.param("i", itemId)
			.update();
	}

	/** Items con recordatorio puesto (para marcar las tarjetas). */
	@Transactional(readOnly = true)
	List<UUID> of(UUID userId) {
		return jdbc.sql("SELECT item_id FROM release_reminders WHERE user_id = :u ORDER BY created_at DESC LIMIT 5000")
			.param("u", userId)
			.query(UUID.class)
			.list();
	}

	/**
	 * Avisa de lo que ya ha salido y borra esos recordatorios. Mira también los días anteriores: si el
	 * servidor estaba apagado esa mañana, el aviso llega a la siguiente. Quien ya recibió el de su lista
	 * de deseos no lo recibe dos veces.
	 * @return avisos enviados
	 */
	int send(LocalDate day) {
		List<UUID> waiting = jdbc.sql("SELECT DISTINCT item_id FROM release_reminders").query(UUID.class).list();
		Map<UUID, ItemSummary> known = refs.summaries(waiting);
		int sent = 0;
		for (UUID id : waiting) {
			ItemSummary item = known.get(id);
			if (item == null || !item.published() || item.releaseDate() == null || item.releaseDate().isAfter(day)) {
				continue;
			}
			String route = "/h/" + refs.ref(item).hobby() + "/items/" + id;
			List<UUID> people = jdbc.sql("DELETE FROM release_reminders WHERE item_id = :i RETURNING user_id")
				.param("i", id)
				.query(UUID.class)
				.list();
			for (UUID user : people) {
				if (alerts.claim(user, id, Kind.RELEASED, clock.instant())) {
					events.publishEvent(new WishlistItemAvailable(user, id, Kind.RELEASED.name(), ItemRefs.title(item), null,
							null, null, route));
					sent++;
				}
			}
		}
		return sent;
	}

}
