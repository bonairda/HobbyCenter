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

	private final ShopSalesService sales;

	private final com.hobbycenter.ledger.LedgerBooks ledger;

	ReservationService(JdbcClient jdbc, ShopService shops, ApplicationEventPublisher events, Clock clock,
			com.hobbycenter.shared.safety.ContentGuard guard, ShopSalesService sales,
			com.hobbycenter.ledger.LedgerBooks ledger) {
		this.ledger = ledger;
		this.sales = sales;
		this.guard = guard;
		this.jdbc = jdbc;
		this.shops = shops;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * Reserva o pedido (ADR-107). Un pedido ({@code kind = ORDER}) se paga a la tienda: en la tienda,
	 * contra reembolso, por Bizum o por transferencia; se recoge o se envía.
	 */
	record Reservation(UUID id, UUID shopId, UUID productId, UUID itemId, String itemTitle, UUID userId, int quantity,
			int priceCents, String currency, String status, String message, Integer soldAmountCents,
			Instant createdAt, Instant confirmedAt, Instant completedAt, Instant expiresAt, String kind,
			String fulfilment, String paymentMethod, int shippingCents, String shipName, String shipAddress,
			String shipPhone, Instant paidAt, Instant shippedAt, String tracking) {

		boolean open() {
			return "PENDING".equals(status) || "CONFIRMED".equals(status);
		}

		boolean order() {
			return "ORDER".equals(kind);
		}

		/** Lo que se paga: los productos y, si se envía, el envío. */
		int total() {
			return priceCents * quantity + shippingCents;
		}

	}

	/** Datos de un pedido. {@code shipName}, {@code shipAddress} y {@code shipPhone} solo con envío. */
	record OrderData(int quantity, String fulfilment, String paymentMethod, String shipName, String shipAddress,
			String shipPhone, String message) {
	}

	/** Un pedido sin pagar caduca a los 7 días (como una reserva sin recoger). */
	static final Duration UNPAID_TTL = Duration.ofDays(7);

	record Message(UUID id, UUID authorId, boolean asShop, String body, Instant createdAt) {
	}

	private static final String COLUMNS = """
			id, shop_id, product_id, item_id, item_title, user_id, quantity, price_cents, currency, status, message,
			sold_amount_cents, created_at, confirmed_at, completed_at, expires_at, kind, fulfilment, payment_method,
			shipping_cents, ship_name, ship_address, ship_phone, paid_at, shipped_at, tracking""";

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

	/**
	 * Compra directa (ADR-107): aparta las existencias al momento y queda «confirmado» sin esperar a la
	 * tienda; la tienda marca el pago y el envío. Sin pagar, caduca a los 7 días.
	 */
	Reservation order(UUID userId, UUID shopId, UUID productId, OrderData d) {
		if (shops.role(shopId, userId).isPresent()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "own-shop", "You can't buy in your own shop");
		}
		ShopSalesService.Sales sales = salesOf(shopId);
		boolean shipping = "SHIPPING".equals(d.fulfilment());
		if (!"PICKUP".equals(d.fulfilment()) && !shipping) {
			throw ApiException.badRequest("validation", "fulfilment: PICKUP or SHIPPING");
		}
		if (shipping && !sales.ships()) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "shop-no-shipping", "This shop does not ship");
		}
		if (!sales.paymentMethods().contains(d.paymentMethod())
				|| ("IN_STORE".equals(d.paymentMethod()) && shipping)
				|| ("CASH_ON_DELIVERY".equals(d.paymentMethod()) && !shipping)) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "payment-method",
					"This payment method is not available for this order");
		}
		String name = clean(d.shipName(), 100);
		String address = clean(d.shipAddress(), 300);
		String phone = clean(d.shipPhone(), 30);
		if (shipping && (name == null || address == null)) {
			throw ApiException.badRequest("validation", "shipName and shipAddress: required to ship");
		}
		String message = clean(d.message(), 500);
		if (message != null) {
			guard.check(userId, com.hobbycenter.shared.safety.ContentGuard.Kind.MESSAGE, message);
		}
		if (d.quantity() < 1 || d.quantity() > 20) {
			throw ApiException.badRequest("validation", "quantity: 1-20");
		}
		record P(UUID itemId, String itemTitle, int priceCents, String currency) {
		}
		P product = jdbc.sql("""
				SELECT p.item_id, p.item_title, p.price_cents, p.currency FROM shop_products p
				JOIN shops s ON s.id = p.shop_id
				WHERE p.id = :p AND p.shop_id = :s AND p.visible AND s.status = 'ACTIVE'
				""").param("p", productId).param("s", shopId).query(P.class).optional()
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Product not found"));
		long open = jdbc.sql("""
				SELECT count(*) FROM shop_reservations WHERE shop_id = :s AND user_id = :u AND status IN ('PENDING', 'CONFIRMED')
				""").param("s", shopId).param("u", userId).query(Long.class).single();
		if (open >= MAX_OPEN_PER_SHOP) {
			throw new ApiException(HttpStatus.CONFLICT, "reservation-limit", "Too many open orders in this shop");
		}
		int taken = jdbc.sql("UPDATE shop_products SET stock = stock - :q, updated_at = now() WHERE id = :p AND stock >= :q")
			.param("q", d.quantity())
			.param("p", productId)
			.update();
		if (taken == 0) {
			throw new ApiException(HttpStatus.CONFLICT, "out-of-stock", "Not enough stock");
		}
		UUID id = Ids.newId();
		Instant now = clock.instant();
		jdbc.sql("""
				INSERT INTO shop_reservations (id, shop_id, product_id, item_id, item_title, user_id, quantity, price_cents,
				                               currency, status, message, created_at, confirmed_at, expires_at, kind,
				                               fulfilment, payment_method, shipping_cents, ship_name, ship_address, ship_phone)
				VALUES (:id, :shop, :product, :item, :title, :user, :qty, :price, :currency, 'CONFIRMED', :message, :now,
				        :now, :expires, 'ORDER', :fulfilment, :method, :shippingCents, :name, :address, :phone)
				""")
			.param("id", id).param("shop", shopId).param("product", productId).param("item", product.itemId())
			.param("title", product.itemTitle()).param("user", userId).param("qty", d.quantity())
			.param("price", product.priceCents()).param("currency", product.currency())
			.param("message", message, java.sql.Types.VARCHAR)
			.param("now", java.sql.Timestamp.from(now)).param("expires", java.sql.Timestamp.from(now.plus(UNPAID_TTL)))
			.param("fulfilment", d.fulfilment()).param("method", d.paymentMethod())
			.param("shippingCents", shipping && sales.shippingCents() != null ? sales.shippingCents() : 0)
			.param("name", shipping ? name : null, java.sql.Types.VARCHAR)
			.param("address", shipping ? address : null, java.sql.Types.VARCHAR)
			.param("phone", shipping ? phone : null, java.sql.Types.VARCHAR)
			.update();
		Reservation r = find(id);
		String shopName = shopName(shopId);
		for (UUID member : members(shopId)) {
			events.publishEvent(new ReservationUpdated(member, userId, id, r.itemTitle(), shopName, "ORDER", null));
		}
		return r;
	}

	/** La tienda ha cobrado el pedido: ya no caduca. */
	Reservation markPaid(UUID id, UUID userId) {
		Reservation r = lock(id);
		shops.requireRole(r.shopId(), userId, false);
		requireOpenOrder(r);
		if (r.paidAt() != null) {
			throw new ApiException(HttpStatus.CONFLICT, "reservation-closed", "Already paid");
		}
		jdbc.sql("UPDATE shop_reservations SET paid_at = :now, expires_at = NULL WHERE id = :id")
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.param("id", id)
			.update();
		return changedAs(id, userId, "PAID");
	}

	/** La tienda lo ha enviado (con el seguimiento, si lo hay). */
	Reservation ship(UUID id, UUID userId, String tracking) {
		Reservation r = lock(id);
		shops.requireRole(r.shopId(), userId, false);
		requireOpenOrder(r);
		if (!"SHIPPING".equals(r.fulfilment()) || r.shippedAt() != null) {
			throw new ApiException(HttpStatus.CONFLICT, "reservation-closed", "This order can't be shipped");
		}
		jdbc.sql("UPDATE shop_reservations SET shipped_at = :now, tracking = :t, expires_at = NULL WHERE id = :id")
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.param("t", clean(tracking, 100), java.sql.Types.VARCHAR)
			.param("id", id)
			.update();
		return changedAs(id, userId, "SHIPPED");
	}

	/** El comprador confirma que le ha llegado un pedido enviado: queda vendido por su importe. */
	Reservation received(UUID id, UUID userId) {
		Reservation r = lock(id);
		if (!r.userId().equals(userId)) {
			throw new ApiException(HttpStatus.NOT_FOUND, "not-found", "Reservation not found");
		}
		requireOpenOrder(r);
		if (r.shippedAt() == null) {
			throw new ApiException(HttpStatus.CONFLICT, "reservation-closed", "The order has not been shipped yet");
		}
		jdbc.sql("UPDATE shop_reservations SET status = 'COMPLETED', completed_at = :now, sold_amount_cents = :amount WHERE id = :id")
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.param("amount", r.total())
			.param("id", id)
			.update();
		record(r, r.total());
		return changed(id, userId);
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
		Reservation r = lock(id);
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
		Reservation r = lock(id);
		shops.requireRole(r.shopId(), userId, false);
		requireStatus(r, "CONFIRMED");
		int amount = amountCents != null ? amountCents : r.total();
		jdbc.sql("UPDATE shop_reservations SET status = 'COMPLETED', completed_at = :now, sold_amount_cents = :amount WHERE id = :id")
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.param("amount", amount)
			.param("id", id)
			.update();
		record(r, amount);
		return changed(id, userId);
	}

	/** Lo vendido queda en las compras y ventas de la tienda y de quien lo compra (ADR-197). */
	private void record(Reservation r, long amountCents) {
		UUID hobby = jdbc.sql("SELECT hobby_id FROM shop_products WHERE id = :p")
			.param("p", r.productId())
			.query(UUID.class)
			.optional()
			.orElse(null);
		java.time.LocalDate today = java.time.LocalDate.now(clock);
		String source = "shop:" + r.id();
		ledger.recordSale(com.hobbycenter.ledger.LedgerBooks.Owner.shop(r.shopId()), r.itemId(), hobby, r.itemTitle(),
				r.quantity(), amountCents, r.currency(), today, source);
		ledger.recordPurchase(com.hobbycenter.ledger.LedgerBooks.Owner.user(r.userId()), r.itemId(), hobby, r.itemTitle(),
				r.quantity(), amountCents, r.currency(), today, source);
	}

	/**
	 * La cancela el usuario o la tienda; si estaba confirmada, devuelve las existencias.
	 * @param reason por qué (opcional): queda en la conversación y va en el aviso
	 */
	Reservation cancel(UUID id, UUID userId, String reason) {
		Reservation r = lock(id);
		requireParty(r, userId);
		if (!r.open()) {
			throw new ApiException(HttpStatus.CONFLICT, "reservation-closed", "This reservation is closed");
		}
		// Un pedido ya enviado solo lo puede cancelar la tienda (p. ej., si se lo devuelven)
		if (r.shippedAt() != null && r.userId().equals(userId)) {
			throw new ApiException(HttpStatus.CONFLICT, "order-shipped", "The order has already been shipped");
		}
		close(r, "CANCELLED");
		String why = clean(reason, 500);
		if (why != null) {
			insertMessage(r, userId, why);
		}
		return changed(id, userId, why);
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
		UUID msgId = insertMessage(r, userId, body);
		String shopName = shopName(r.shopId());
		for (UUID recipient : otherSide(r, userId)) {
			events.publishEvent(new ReservationMessagePosted(recipient, userId, id, r.itemTitle(), shopName));
		}
		return jdbc.sql("SELECT id, author_id, as_shop, body, created_at FROM shop_reservation_messages WHERE id = :id")
			.param("id", msgId)
			.query(Message.class)
			.single();
	}

	private UUID insertMessage(Reservation r, UUID userId, String body) {
		guard.check(userId, com.hobbycenter.shared.safety.ContentGuard.Kind.MESSAGE, body);
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO shop_reservation_messages (id, reservation_id, author_id, as_shop, body, created_at)
				VALUES (:id, :r, :a, :s, :b, :now)
				""").param("id", id).param("r", r.id()).param("a", userId).param("s", !r.userId().equals(userId))
			.param("b", body.strip()).param("now", java.sql.Timestamp.from(clock.instant())).update();
		return id;
	}

	/** Caducan las pendientes sin respuesta y las confirmadas sin recoger (tarea programada). */
	int expire() {
		List<Reservation> due = jdbc.sql("SELECT " + COLUMNS
				+ " FROM shop_reservations WHERE status IN ('PENDING', 'CONFIRMED') AND expires_at <= :now"
				// Las que alguien está cambiando ahora se saltan: caducarán en la siguiente pasada
				+ " FOR UPDATE SKIP LOCKED")
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.query(Reservation.class)
			.list();
		for (Reservation r : due) {
			close(r, "EXPIRED");
			events.publishEvent(new ReservationUpdated(r.userId(), null, r.id(), r.itemTitle(), shopName(r.shopId()),
					"EXPIRED", null));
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
		return changed(id, actor, null);
	}

	private Reservation changed(UUID id, UUID actor, String reason) {
		Reservation r = find(id);
		String shopName = shopName(r.shopId());
		for (UUID recipient : otherSide(r, actor)) {
			events.publishEvent(new ReservationUpdated(recipient, actor, id, r.itemTitle(), shopName, r.status(), reason));
		}
		return r;
	}

	private Reservation changedAs(UUID id, UUID actor, String status) {
		Reservation r = find(id);
		String shopName = shopName(r.shopId());
		for (UUID recipient : otherSide(r, actor)) {
			events.publishEvent(new ReservationUpdated(recipient, actor, id, r.itemTitle(), shopName, status, null));
		}
		return r;
	}

	private static void requireOpenOrder(Reservation r) {
		if (!r.order() || !"CONFIRMED".equals(r.status())) {
			throw new ApiException(HttpStatus.CONFLICT, "reservation-closed", "This order can't change like that");
		}
	}

	private static String clean(String s, int max) {
		if (s == null || s.isBlank()) {
			return null;
		}
		String v = s.strip();
		if (v.length() > max) {
			throw ApiException.badRequest("validation", "Text too long (max " + max + ")");
		}
		return v;
	}

	private ShopSalesService.Sales salesOf(UUID shopId) {
		return sales.get(shopId);
	}

	private void notifyShop(Reservation r, UUID actor) {
		String shopName = shopName(r.shopId());
		for (UUID member : members(r.shopId())) {
			events.publishEvent(new ReservationUpdated(member, actor, r.id(), r.itemTitle(), shopName, "PENDING", null));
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

	/**
	 * Lee la reserva bloqueando su fila hasta el final de la transacción: dos cambios a la vez (doble
	 * clic, la tienda y el usuario, la caducidad) se aplican uno tras otro y el segundo ve el estado
	 * nuevo, así que las existencias no se apartan ni se devuelven dos veces.
	 */
	private Reservation lock(UUID id) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM shop_reservations WHERE id = :id FOR UPDATE")
			.param("id", id)
			.query(Reservation.class)
			.optional()
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not-found", "Reservation not found"));
	}

	private Optional<Reservation> findOptional(UUID id) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM shop_reservations WHERE id = :id")
			.param("id", id)
			.query(Reservation.class)
			.optional();
	}

}
