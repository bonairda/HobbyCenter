package com.hobbycenter.shops.internal;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.digest.DigestSource;

/** Eventos y productos nuevos de las tiendas que sigues (ADR-083). */
@Component
class ShopDigestSource implements DigestSource {

	private final JdbcClient jdbc;

	ShopDigestSource(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public int order() {
		return 30;
	}

	@Override
	public Optional<DigestSection> section(UUID userId, Instant since, String language, int limit) {
		boolean en = "en".equals(language);
		record Row(String title, String detail, String slug, Instant at) {
		}
		List<Row> rows = new ArrayList<>();
		// Eventos anunciados desde el último resumen que aún no han empezado
		jdbc.sql("""
				SELECT e.title, s.name, s.slug, e.starts_at, e.created_at FROM shop_events e
				JOIN shops s ON s.id = e.shop_id
				JOIN shop_followers f ON f.shop_id = s.id AND f.user_id = :u
				WHERE s.status = 'ACTIVE' AND e.status = 'ACTIVE' AND e.created_at > :since AND e.starts_at > now()
				""")
			.param("u", userId)
			.param("since", Timestamp.from(since))
			.query((rs, n) -> new Row(rs.getString("title"),
					rs.getString("name") + " · " + rs.getTimestamp("starts_at").toInstant().toString().substring(0, 10),
					rs.getString("slug"), rs.getTimestamp("created_at").toInstant()))
			.list()
			.forEach(rows::add);
		// Productos nuevos, agrupados por tienda
		jdbc.sql("""
				SELECT s.name, s.slug, count(*) AS n, max(p.created_at) AS at FROM shop_products p
				JOIN shops s ON s.id = p.shop_id
				JOIN shop_followers f ON f.shop_id = s.id AND f.user_id = :u
				WHERE s.status = 'ACTIVE' AND p.visible AND p.stock > 0 AND p.created_at > :since
				GROUP BY s.name, s.slug
				""")
			.param("u", userId)
			.param("since", Timestamp.from(since))
			.query((rs, n) -> {
				int count = rs.getInt("n");
				String text = count == 1 ? (en ? "1 new product" : "1 producto nuevo")
						: count + (en ? " new products" : " productos nuevos");
				return new Row(text, rs.getString("name"), rs.getString("slug"), rs.getTimestamp("at").toInstant());
			})
			.list()
			.forEach(rows::add);
		if (rows.isEmpty()) {
			return Optional.empty();
		}
		List<DigestEntry> entries = rows.stream()
			.sorted((a, b) -> b.at().compareTo(a.at()))
			.limit(limit)
			.map(r -> new DigestEntry(r.title(), r.detail(), "/s/" + r.slug()))
			.toList();
		return Optional.of(new DigestSection("SHOPS", en ? "Shops you follow" : "Tiendas que sigues", entries,
				rows.size()));
	}

}
