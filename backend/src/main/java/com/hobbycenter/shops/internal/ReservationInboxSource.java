package com.hobbycenter.shops.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.inbox.InboxSource;

/**
 * Conversaciones de las reservas en la bandeja única (ADR-094): las propias (con la tienda) y,
 * para su equipo, las de las tiendas donde trabaja (con la persona que reservó).
 */
@Component
class ReservationInboxSource implements InboxSource {

	private final JdbcClient jdbc;

	ReservationInboxSource(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public String source() {
		return "RESERVATION";
	}

	@Override
	public List<InboxThread> threads(UUID userId, int limit) {
		return jdbc.sql("""
				SELECT r.id, r.user_id, r.item_title, s.name AS shop, m.author_id, m.body, m.created_at,
				       (r.user_id = :u) AS mine
				FROM shop_reservations r
				JOIN shops s ON s.id = r.shop_id
				JOIN LATERAL (SELECT author_id, body, created_at FROM shop_reservation_messages
				              WHERE reservation_id = r.id ORDER BY created_at DESC LIMIT 1) m ON true
				WHERE r.user_id = :u
				   OR r.shop_id IN (SELECT shop_id FROM shop_members WHERE user_id = :u)
				ORDER BY m.created_at DESC LIMIT :limit
				""")
			.param("u", userId)
			.param("limit", limit)
			.query((rs, n) -> {
				UUID id = rs.getObject("id", UUID.class);
				boolean mine = rs.getBoolean("mine");
				String body = rs.getString("body");
				String oneLine = body == null ? "" : body.replaceAll("\s+", " ").strip();
				return new InboxThread(source(), id, rs.getString("shop") + " · " + rs.getString("item_title"),
						mine ? null : rs.getObject("user_id", UUID.class),
						oneLine.length() > 140 ? oneLine.substring(0, 139) + "…" : oneLine,
						rs.getObject("author_id", UUID.class), rs.getTimestamp("created_at").toInstant(),
						"/reservations/" + id, "local_mall");
			})
			.list();
	}

	@Override
	public List<InboxThread> search(UUID userId, String text, String like, int limit) {
		return jdbc.sql("""
				SELECT r.id, r.user_id, r.item_title, s.name AS shop, m.author_id, m.body, m.created_at
				FROM shop_reservations r
				JOIN shops s ON s.id = r.shop_id
				JOIN shop_reservation_messages m ON m.reservation_id = r.id
				WHERE (r.user_id = :u OR r.shop_id IN (SELECT shop_id FROM shop_members WHERE user_id = :u))
				  AND hc_unaccent(lower(m.body)) LIKE hc_unaccent(:q)
				ORDER BY m.created_at DESC LIMIT :limit
				""").param("u", userId).param("q", like).param("limit", limit).query((rs, n) -> {
			UUID id = rs.getObject("id", UUID.class);
			UUID customer = rs.getObject("user_id", UUID.class);
			return new InboxThread(source(), id, rs.getString("shop") + " · " + rs.getString("item_title"),
					customer.equals(userId) ? null : customer, InboxSource.around(rs.getString("body"), text),
					rs.getObject("author_id", UUID.class), rs.getTimestamp("created_at").toInstant(),
					"/reservations/" + id, "local_mall");
		}).list();
	}

}
