package com.hobbycenter.marketplace.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.inbox.InboxSource;

/** Conversaciones de las compras e intercambios del mercado en la bandeja única (ADR-094). */
@Component
class MarketplaceInboxSource implements InboxSource {

	private final JdbcClient jdbc;

	private final MarketplaceService marketplace;

	MarketplaceInboxSource(JdbcClient jdbc, MarketplaceService marketplace) {
		this.jdbc = jdbc;
		this.marketplace = marketplace;
	}

	@Override
	public String source() {
		return "MARKETPLACE";
	}

	@Override
	public List<InboxThread> threads(UUID userId, int limit) {
		record Row(UUID id, UUID other, UUID itemId, UUID author, String body, java.time.Instant at) {
		}
		return jdbc.sql("""
				SELECT t.id, CASE WHEN t.seller_id = :u THEN t.buyer_id ELSE t.seller_id END AS other, l.item_id,
				       m.author_id, m.body, m.created_at
				FROM marketplace_transactions t
				JOIN marketplace_listings l ON l.id = t.listing_id
				JOIN LATERAL (SELECT author_id, body, created_at FROM marketplace_messages
				              WHERE transaction_id = t.id ORDER BY id DESC LIMIT 1) m ON true
				WHERE t.seller_id = :u OR t.buyer_id = :u
				ORDER BY m.created_at DESC LIMIT :limit
				""")
			.param("u", userId)
			.param("limit", limit)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
					rs.getObject(4, UUID.class), rs.getString(5), rs.getTimestamp(6).toInstant()))
			.list()
			.stream()
			.map(r -> new InboxThread(source(), r.id(), marketplace.title(r.itemId()), r.other(), excerpt(r.body()),
					r.author(), r.at(), "/marketplace/transactions/" + r.id(), "storefront"))
			.toList();
	}

	@Override
	public List<InboxThread> search(UUID userId, String text, String like, int limit) {
		record Row(UUID id, UUID other, UUID itemId, UUID author, String body, java.time.Instant at) {
		}
		return jdbc.sql("""
				SELECT t.id, CASE WHEN t.seller_id = :u THEN t.buyer_id ELSE t.seller_id END AS other, l.item_id,
				       m.author_id, m.body, m.created_at
				FROM marketplace_transactions t
				JOIN marketplace_listings l ON l.id = t.listing_id
				JOIN marketplace_messages m ON m.transaction_id = t.id
				WHERE (t.seller_id = :u OR t.buyer_id = :u) AND hc_unaccent(lower(m.body)) LIKE hc_unaccent(:q)
				ORDER BY m.created_at DESC LIMIT :limit
				""")
			.param("u", userId)
			.param("q", like)
			.param("limit", limit)
			.query((rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
					rs.getObject(4, UUID.class), rs.getString(5), rs.getTimestamp(6).toInstant()))
			.list()
			.stream()
			.map(r -> new InboxThread(source(), r.id(), marketplace.title(r.itemId()), r.other(),
					InboxSource.around(r.body(), text), r.author(), r.at(), "/marketplace/transactions/" + r.id(),
					"storefront"))
			.toList();
	}

	private static String excerpt(String body) {
		String oneLine = body == null ? "" : body.replaceAll("\s+", " ").strip();
		return oneLine.length() > 140 ? oneLine.substring(0, 139) + "…" : oneLine;
	}

}
