package com.hobbycenter.shops.internal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shops.ShopEvents.ReservationMessagePosted;
import com.hobbycenter.shops.ShopEvents.ReservationUpdated;

/**
 * Reservas en tiendas (ADR-078): el usuario reserva un producto; la tienda la confirma (aparta
 * las existencias), la marca como vendida con su importe o la cancela; el usuario también puede
 * cancelarla. Las pendientes caducan si la tienda no responde y las confirmadas si no se recogen.
 */
@Service
@Transactional
class ReservationService {

	static final Duration PENDING_TTL = Duration.ofHours(48);

	static final Duration PICKUP_TTL = Duration.ofDays(7);

	/** Reservas abiertas por persona y tienda. */
	static final int MAX_OPEN_PER_SHOP = 10;

	private final JdbcClient jdbc;

	private final ShopService shops;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final com.hobbycenter.shared.safety.ContentGuard guard;

	ReservationService(JdbcClient jdbc, ShopService shops, ApplicationEventPublisher events, Clock clock, com.hobbycenter.shared.safety.ContentGuard guard) {
		this.guard = guard;
		this.jdbc = jdbc;
		this.shops = shops;
		this.events = events;
		this.clock = clock;
	}

	record Reservation(UUID id, UUID shopId, UUID productId, UUID itemId, String itemTitle, UUID userId, int quantity,
			int priceCents, String currency, String status, String message, Integer soldAmountCents,
			Instant createdAt, Instant confirmedAt, Instant completedAt, Instant expiresAt) {

		boolean open() {
			return "PENDING".equals(status) || "CONFIRMED".equals(status);
		}

	}

	record Message(UUID id, UUID authorId, boolean asShop, String body, Instant createdAt) {
	}

	private static final String COLUMNS = """
			id, shop_id, product_id, item_id, item_title, user_id, quantity, price_cents, currency, status, message,
			sold_amount_cents, created_at, confirmed_at, completed_at, expires_at""";

	Reservation create(UUID userId, UUID shopId, UUID productId, int quantity, String message) {
		if (shops.role(shopId, userId).isPresent()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "own-shop", "You can't reserve in your own shop");
		}
		if (message != null && !message.isBlank()) {
			guard.check(userId, com.hobbycenter.shared.safety.ContentGuard.Kind.MESSAGE, message);
		}
		record P(UUID itemId, String itemTitle, int priceCents, String currency, int stock) {
		}
		P product = jdbc.sql("""
				SELECT p.item_id, p.item_title, p.price_cents, p.currency, p.stock FROM shop_products p
				JOIN shops s ON s.id = p.shop_id
				WHERE p.id = :p AND p.shop_id = :s AND p.visible AND s.status = 'ACTIVE'
				""").param("p", productId).param("s", shopId).query(P.class).optional()
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Product not found"));
		if (product.stock() < quantity) {
			throw new ApiException(HttpStatus.CONFLICT, "out-of-stock", "Not enough stock");
		}
		long open = jdbc.sql("""
				SELECT count(*) FROM shop_reservations WHERE shop_id = :s AND user_id = :u AND status IN ('PENDING', 'CONFIRMED')
				""").param("s", shopId).param("u", userId).query(Long.class).single();
		if (open >= MAX_OPEN_PER_SHOP) {
			throw new ApiException(HttpStatus.CONFLICT, "reservation-limit", "Too many open reservations in this shop");
		}
		UUID id = Ids.newId();
		Instant now = clock.instant();
		jdbc.sql("""
				INSERT INTO shop_reservations (id, shop_id, product_id, item_id, item_title, user_id, quantity, price_cents,
				                               currency, status, message, created_at, expires_at)
				VALUES (:id, :shop, :product, :item, :title, :user, :qty, :price, :currency, 'PENDING', :message, :now, :expires)
				""")
			.param("id", id).param("shop", shopId).param("product", productId).param("item", product.itemId())
			.param("title", product.itemTitle()).param("user", userId).param("qty", quantity)
			.param("price", product.priceCents()).param("currency", product.currency())
			.param("message", message == null || message.isBlank() ? null : message.strip())
			.param("now", java.sql.Timestamp.from(now)).param("expires", java.sql.Timestamp.from(now.plus(PENDING_TTL)))
			.update();
		Reservation r = find(id);
		notifyShop(r, userId);
		return r;
	}

	@Transactional(readOnly = true)
	Reservation get(UUID id, UUID viewer) {
		Reservation r = find(id);
		requireParty(r, viewer);
		return r;
	}

	@Transactional(readOnly = true)
	List<Reservation> mine(UUID userId) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM shop_reservations WHERE user_id = :u ORDER BY created_at DESC LIMIT 200")
			.param("u", userId)
			.query(Reservation.class)
			.list();
	}

	@Transactional(readOnly = true)
	List<Reservation> forShop(UUID shopId, UUID userId, boolean openOnly) {
		shops.requireRole(shopId, userId, false);
		return jdbc.sql("SELECT " + COLUMNS + " FROM shop_reservations WHERE shop_id = :s"
				+ (openOnly ? " AND status IN ('PENDING', 'CONFIRMED')" : "")
				+ " ORDER BY CASE status WHEN 'PENDING' THEN 0 WHEN 'CONFIRMED' THEN 1 ELSE 2 END, created_at DESC LIMIT 300")
			.param("s", shopId)
			.query(Reservation.class)
			.list();
	}

	/** La tienda la confirma: aparta las existencias y da 7 días para recogerla. */
	Reservation confirm(UUID id, UUID userId) {
		Reservation r = find(id);
		shops.requireRole(r.shopId(), userId, false);
		requireStatus(r, "PENDING");
		int taken = jdbc.sql("UPDATE shop_products SET stock = stock - :q, updated_at = now() WHERE id = :p AND stock >= :q")
			.param("q", r.quantity())
			.param("p", r.productId())
			.update();
		if (taken == 0) {
			throw new ApiException(HttpStatus.CONFLICT, "out-of-stock", "Not enough stock");
		}
		Instant now = clock.instant();
		jdbc.sql("UPDATE shop_reservations SET status = 'CONFIRMED', confirmed_at = :now, expires_at = :exp WHERE id = :id")
			.param("now", java.sql.Timestamp.from(now))
			.param("exp", java.sql.Timestamp.from(now.plus(PICKUP_TTL)))
			.param("id", id)
			.update();
		return changed(id, userId);
	}

	/** Vendida: queda registrada la venta con su importe (ADR-075). */
	Reservation complete(UUID id, UUID userId, Integer amountCents) {
		Reservation r = find(id);
		shops.requireRole(r.shopId(), userId, false);
		requireStatus(r, "CONFIRMED");
		int amount = amountCents != null ? amountCents : r.priceCents() * r.quantity();
		jdbc.sql("UPDATE shop_reservations SET status = 'COMPLETED', completed_at = :now, sold_amount_cents = :amount WHERE id = :id")
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.param("amount", amount)
			.param("id", id)
			.update();
		return changed(id, userId);
	}

	/** La cancela el usuario o la tienda; si estaba confirmada, devuelve las existencias. */
	Reservation cancel(UUID id, UUID userId) {
		Reservation r = find(id);
		requireParty(r, userId);
		if (!r.open()) {
			throw new ApiException(HttpStatus.CONFLICT, "reservation-closed", "This reservation is closed");
		}
		close(r, "CANCELLED");
		return changed(id, userId);
	}

	@Transactional(readOnly = true)
	List<Message> messages(UUID id, UUID viewer) {
		requireParty(find(id), viewer);
		return jdbc.sql("SELECT id, author_id, as_shop, body, created_at FROM shop_reservation_messages WHERE reservation_id = :r ORDER BY created_at")
			.param("r", id)
			.query(Message.class)
			.list();
	}

	Message post(UUID id, UUID userId, String body) {
		Reservation r = find(id);
		requireParty(r, userId);
		boolean asShop = !r.userId().equals(userId);
		guard.check(userId, com.hobbycenter.shared.safety.ContentGuard.Kind.MESSAGE, body);
		UUID msgId = Ids.newId();
		jdbc.sql("""
				INSERT INTO shop_reservation_messages (id, reservation_id, author_id, as_shop, body, created_at)
				VALUES (:id, :r, :a, :s, :b, :now)
				""").param("id", msgId).param("r", id).param("a", userId).param("s", asShop).param("b", body.strip())
			.param("now", java.sql.Timestamp.from(clock.instant())).update();
		String shopName = shopName(r.shopId());
		for (UUID recipient : otherSide(r, userId)) {
			events.publishEvent(new ReservationMessagePosted(recipient, userId, id, r.itemTitle(), shopName));
		}
		return jdbc.sql("SELECT id, author_id, as_shop, body, created_at FROM shop_reservation_messages WHERE id = :id")
			.param("id", msgId)
			.query(Message.class)
			.single();
	}

	/** Caducan las pendientes sin respuesta y las confirmadas sin recoger (tarea programada). */
	int expire() {
		List<Reservation> due = jdbc.sql("SELECT " + COLUMNS
				+ " FROM shop_reservations WHERE status IN ('PENDING', 'CONFIRMED') AND expires_at <= :now")
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.query(Reservation.class)
			.list();
		for (Reservation r : due) {
			close(r, "EXPIRED");
			events.publishEvent(new ReservationUpdated(r.userId(), null, r.id(), r.itemTitle(), shopName(r.shopId()),
					"EXPIRED"));
		}
		return due.size();
	}

	boolean isMember(Reservation r, UUID userId) {
		return shops.role(r.shopId(), userId).isPresent();
	}

	private void close(Reservation r, String status) {
		if ("CONFIRMED".equals(r.status())) {
			jdbc.sql("UPDATE shop_products SET stock = stock + :q, updated_at = now() WHERE id = :p")
				.param("q", r.quantity())
				.param("p", r.productId())
				.update();
		}
		jdbc.sql("UPDATE shop_reservations SET status = :st WHERE id = :id").param("st", status).param("id", r.id()).update();
	}

	private Reservation changed(UUID id, UUID actor) {
		Reservation r = find(id);
		String shopName = shopName(r.shopId());
		for (UUID recipient : otherSide(r, actor)) {
			events.publishEvent(new ReservationUpdated(recipient, actor, id, r.itemTitle(), shopName, r.status()));
		}
		return r;
	}

	private void notifyShop(Reservation r, UUID actor) {
		String shopName = shopName(r.shopId());
		for (UUID member : members(r.shopId())) {
			events.publishEvent(new ReservationUpdated(member, actor, r.id(), r.itemTitle(), shopName, "PENDING"));
		}
	}

	/** El usuario si actúa la tienda; el equipo si actúa el usuario. */
	private List<UUID> otherSide(Reservation r, UUID actor) {
		return r.userId().equals(actor) ? members(r.shopId()) : List.of(r.userId());
	}

	private List<UUID> members(UUID shopId) {
		return jdbc.sql("SELECT user_id FROM shop_members WHERE shop_id = :s").param("s", shopId).query(UUID.class).list();
	}

	private String shopName(UUID shopId) {
		return shops.find(shopId).map(ShopService.Shop::name).orElse("");
	}

	private void requireParty(Reservation r, UUID userId) {
		if (!r.userId().equals(userId) && shops.role(r.shopId(), userId).isEmpty()) {
			throw new ApiException(HttpStatus.NOT_FOUND, "not-found", "Reservation not found");
		}
	}

	private static void requireStatus(Reservation r, String status) {
		if (!status.equals(r.status())) {
			throw new ApiException(HttpStatus.CONFLICT, "reservation-closed", "This reservation can't change like that");
		}
	}

	private Reservation find(UUID id) {
		return findOptional(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Reservation not found"));
	}

	private Optional<Reservation> findOptional(UUID id) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM shop_reservations WHERE id = :id")
			.param("id", id)
			.query(Reservation.class)
			.optional();
	}

}
