package com.hobbycenter.content.internal;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.shared.pricing.PriceSource;

/**
 * El precio de Cardmarket que traen las cartas (ADR-179): el atributo que el tipo declara como precio
 * en {@code set_grouping.price}, en céntimos. Sirve para valorar la colección cuando no hay ventas propias.
 */
@Component
class CardPriceSource implements PriceSource {

	private final JdbcClient jdbc;

	private final HobbyCatalog hobbies;

	private final Clock clock;

	CardPriceSource(JdbcClient jdbc, HobbyCatalog hobbies, Clock clock) {
		this.jdbc = jdbc;
		this.hobbies = hobbies;
		this.clock = clock;
	}

	@Override
	public List<PricePoint> prices(Collection<UUID> itemIds, Instant since) {
		if (itemIds.isEmpty()) {
			return List.of();
		}
		Instant now = clock.instant();
		List<PricePoint> out = new ArrayList<>();
		for (ContentTypeSummary type : hobbies.publicContentTypes()) {
			String attribute = type.setGrouping() == null ? null : type.setGrouping().price();
			if (attribute == null || attribute.isBlank()) {
				continue;
			}
			out.addAll(jdbc.sql("""
					SELECT id, cents, currency
					FROM (SELECT id, coalesce(nullif(attributes -> :price ->> 'currency', ''), 'EUR') AS currency,
					             CASE WHEN jsonb_typeof(attributes -> :price -> 'amount') = 'number'
					                  THEN (attributes -> :price ->> 'amount')::bigint END AS cents
					      FROM items WHERE id IN (:items) AND content_type_id = :type) x
					WHERE cents > 0
					""")
				.param("price", attribute)
				.param("items", itemIds)
				.param("type", type.id())
				.query((rs, n) -> new PricePoint(rs.getObject(1, UUID.class), null, rs.getLong(2), rs.getString(3),
						Kind.MARKET, null, now))
				.list());
		}
		return out;
	}

}
