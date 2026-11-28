package com.hobbycenter.shops.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shops.ShopEvents.ShopEventCancelled;

/**
 * Eventos y torneos de las tiendas (ADR-080, Tienda Pro): fecha, plazas y precio opcionales;
 * la gente se apunta y se desapunta; si la tienda lo cancela, se avisa a los apuntados.
 */
@Service
@Transactional
class ShopEventService {

	static final String FEATURE = "shop.events";

	private final JdbcClient jdbc;

	private final ShopService shops;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	ShopEventService(JdbcClient jdbc, ShopService shops, ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.shops = shops;
		this.events = events;
		this.clock = clock;
	}

	record ShopEvent(UUID id, UUID shopId, String title, String description, Instant startsAt, Instant endsAt,
			Integer capacity, Integer priceCents, String currency, String status, Instant createdAt, int signups) {
	}

	record EventData(String title, String description, Instant startsAt, Instant endsAt, Integer capacity,
			Integer priceCents) {
	}

	private static final String SELECT = """
			SELECT e.id, e.shop_id, e.title, e.description, e.starts_at, e.ends_at, e.capacity, e.price_cents, e.currency,
			       e.status, e.created_at, (SELECT count(*) FROM shop_event_signups s WHERE s.event_id = e.id)::int AS signups
			FROM shop_events e""";

	ShopEvent create(UUID shopId, UUID userId, EventData d) {
		shops.requireRole(shopId, userId, true);
		if (!shops.shopHas(shopId, FEATURE)) {
			throw new ApiException(HttpStatus.FORBIDDEN, "shop-pro-required", "This needs Shop Pro");
		}
		validate(d);
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO shop_events (id, shop_id, title, description, starts_at, ends_at, capacity, price_cents, created_by)
				VALUES (:id, :shop, :title, :description, :starts, :ends, :capacity, :price, :user)
				""").param("id", id).param("shop", shopId).param("title", d.title().strip())
			.param("description", blank(d.description())).param("starts", java.sql.Timestamp.from(d.startsAt()))
			.param("ends", d.endsAt() == null ? null : java.sql.Timestamp.from(d.endsAt()))
			.param("capacity", d.capacity()).param("price", d.priceCents()).param("user", userId).update();
		return get(id);
	}

	ShopEvent update(UUID eventId, UUID userId, EventData d) {
		ShopEvent e = get(eventId);
		shops.requireRole(e.shopId(), userId, true);
		validate(d);
		if (d.capacity() != null && d.capacity() < e.signups()) {
			throw new ApiException(HttpStatus.CONFLICT, "capacity-below-signups", "More people already signed up");
		}
		jdbc.sql("""
				UPDATE shop_events SET title = :title, description = :description, starts_at = :starts, ends_at = :ends,
				  capacity = :capacity, price_cents = :price, updated_at = now()
				WHERE id = :id
				""").param("title", d.title().strip()).param("description", blank(d.description()))
			.param("starts", java.sql.Timestamp.from(d.startsAt()))
			.param("ends", d.endsAt() == null ? null : java.sql.Timestamp.from(d.endsAt()))
			.param("capacity", d.capacity()).param("price", d.priceCents()).param("id", eventId).update();
		return get(eventId);
	}

	/** Cancelar avisa a quien se apuntó. */
	ShopEvent cancel(UUID eventId, UUID userId) {
		ShopEvent e = get(eventId);
		shops.requireRole(e.shopId(), userId, true);
		if ("CANCELLED".equals(e.status())) {
			return e;
		}
		jdbc.sql("UPDATE shop_events SET status = 'CANCELLED', updated_at = now() WHERE id = :id").param("id", eventId).update();
		String shopName = shops.find(e.shopId()).map(ShopService.Shop::name).orElse("");
		for (UUID attendee : signups(eventId)) {
			events.publishEvent(new ShopEventCancelled(attendee, userId, eventId, e.title(), shopName));
		}
		return get(eventId);
	}

	@Transactional(readOnly = true)
	ShopEvent get(UUID id) {
		return jdbc.sql(SELECT + " WHERE e.id = :id").param("id", id).query(ShopEvent.class).optional()
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Event not found"));
	}

	/** Próximos de una tienda (también los de hoy). Con {@code all}, también pasados y cancelados. */
	@Transactional(readOnly = true)
	List<ShopEvent> forShop(UUID shopId, boolean all) {
		String where = all ? " WHERE e.shop_id = :s ORDER BY e.starts_at DESC LIMIT 100"
				: " WHERE e.shop_id = :s AND e.status = 'ACTIVE' AND coalesce(e.ends_at, e.starts_at) >= :now ORDER BY e.starts_at LIMIT 50";
		return jdbc.sql(SELECT + where).param("s", shopId).param("now", java.sql.Timestamp.from(clock.instant()))
			.query(ShopEvent.class).list();
	}

	/** Próximos de todas las tiendas activas (directorio de tiendas). */
	@Transactional(readOnly = true)
	List<ShopEvent> upcoming(int limit) {
		return jdbc.sql(SELECT + " JOIN shops sh ON sh.id = e.shop_id WHERE sh.status = 'ACTIVE' AND e.status = 'ACTIVE'"
				+ " AND coalesce(e.ends_at, e.starts_at) >= :now ORDER BY e.starts_at LIMIT :limit")
			.param("now", java.sql.Timestamp.from(clock.instant())).param("limit", limit).query(ShopEvent.class).list();
	}

	@Transactional(readOnly = true)
	boolean signedUp(UUID eventId, UUID userId) {
		return userId != null && jdbc.sql("SELECT count(*) FROM shop_event_signups WHERE event_id = :e AND user_id = :u")
			.param("e", eventId).param("u", userId).query(Long.class).single() > 0;
	}

	ShopEvent signUp(UUID eventId, UUID userId) {
		ShopEvent e = get(eventId);
		if (!"ACTIVE".equals(e.status()) || e.startsAt().isBefore(clock.instant())) {
			throw new ApiException(HttpStatus.CONFLICT, "event-closed", "Signups are closed");
		}
		// Bloqueo de la fila del evento: dos personas no se llevan la última plaza a la vez
		jdbc.sql("SELECT id FROM shop_events WHERE id = :id FOR UPDATE").param("id", eventId).query(UUID.class).single();
		int taken = jdbc.sql("SELECT count(*) FROM shop_event_signups WHERE event_id = :e").param("e", eventId)
			.query(Integer.class).single();
		if (!signedUp(eventId, userId) && e.capacity() != null && taken >= e.capacity()) {
			throw new ApiException(HttpStatus.CONFLICT, "event-full", "No places left");
		}
		jdbc.sql("INSERT INTO shop_event_signups (event_id, user_id) VALUES (:e, :u) ON CONFLICT DO NOTHING")
			.param("e", eventId).param("u", userId).update();
		return get(eventId);
	}

	ShopEvent leave(UUID eventId, UUID userId) {
		jdbc.sql("DELETE FROM shop_event_signups WHERE event_id = :e AND user_id = :u").param("e", eventId)
			.param("u", userId).update();
		return get(eventId);
	}

	@Transactional(readOnly = true)
	List<UUID> signups(UUID eventId) {
		return jdbc.sql("SELECT user_id FROM shop_event_signups WHERE event_id = :e ORDER BY created_at")
			.param("e", eventId).query(UUID.class).list();
	}

	private void validate(EventData d) {
		if (d.endsAt() != null && d.endsAt().isBefore(d.startsAt())) {
			throw ApiException.badRequest("validation", "endsAt must be after startsAt");
		}
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

}
