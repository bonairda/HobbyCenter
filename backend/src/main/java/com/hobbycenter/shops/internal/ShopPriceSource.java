package com.hobbycenter.shops.internal;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.pricing.PriceSource;

/** Precios de las tiendas (ADR-100): reservas vendidas (venta, por unidad) y productos disponibles (pedido). */
@Component
class ShopPriceSource implements PriceSource {

	private final JdbcClient jdbc;

	ShopPriceSource(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<PricePoint> prices(Collection<UUID> itemIds, Instant since) {
		if (itemIds.isEmpty()) {
			return List.of();
		}
		List<PricePoint> out = new ArrayList<>(jdbc.sql("""
				SELECT r.item_id, p.edition_id, r.sold_amount_cents / r.quantity AS unit, r.currency, p.condition, r.completed_at
				FROM shop_reservations r JOIN shop_products p ON p.id = r.product_id
				WHERE r.item_id IN (:items) AND r.status = 'COMPLETED' AND r.sold_amount_cents > 0 AND r.completed_at >= :since
				""")
			.param("items", itemIds)
			.param("since", Timestamp.from(since))
			.query((rs, n) -> new PricePoint(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getLong(3),
					rs.getString(4), Kind.SALE, rs.getString(5), rs.getTimestamp(6).toInstant()))
			.list());
		out.addAll(jdbc.sql("""
				SELECT p.item_id, p.edition_id, p.price_cents, p.currency, p.condition, p.updated_at
				FROM shop_products p JOIN shops s ON s.id = p.shop_id
				WHERE p.item_id IN (:items) AND s.status = 'ACTIVE' AND p.visible AND p.stock > 0 AND p.price_cents > 0
				""")
			.param("items", itemIds)
			.query((rs, n) -> new PricePoint(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getLong(3),
					rs.getString(4), Kind.ASKING, rs.getString(5), rs.getTimestamp(6).toInstant()))
			.list());
		return out;
	}

}
