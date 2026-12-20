package com.hobbycenter.marketplace.internal;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.pricing.PriceSource;

/** Precios del mercado (ADR-100): compras terminadas (venta) y anuncios activos con precio (pedido). */
@Component
class MarketplacePriceSource implements PriceSource {

	private final JdbcClient jdbc;

	MarketplacePriceSource(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<PricePoint> prices(Collection<UUID> itemIds, Instant since) {
		if (itemIds.isEmpty()) {
			return List.of();
		}
		List<PricePoint> out = new ArrayList<>(jdbc.sql("""
				SELECT l.item_id, l.edition_id, t.amount_cents / t.quantity, t.currency, l.condition, t.completed_at
				FROM marketplace_transactions t JOIN marketplace_listings l ON l.id = t.listing_id
				WHERE l.item_id IN (:items) AND t.status = 'COMPLETED' AND t.amount_cents > 0
				  -- Con algo a cambio, el dinero no es lo que vale
				  AND t.offered_item_ids = '[]'::jsonb AND t.completed_at >= :since
				""")
			.param("items", itemIds)
			.param("since", Timestamp.from(since))
			.query((rs, n) -> new PricePoint(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getLong(3),
					rs.getString(4), Kind.SALE, rs.getString(5), rs.getTimestamp(6).toInstant()))
			.list());
		out.addAll(jdbc.sql("""
				SELECT item_id, edition_id, price_cents, currency, condition, created_at FROM marketplace_listings
				WHERE item_id IN (:items) AND status = 'ACTIVE' AND price_cents > 0 AND expires_at > now()
				""")
			.param("items", itemIds)
			.query((rs, n) -> new PricePoint(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getLong(3),
					rs.getString(4), Kind.ASKING, rs.getString(5), rs.getTimestamp(6).toInstant()))
			.list());
		return out;
	}

}
