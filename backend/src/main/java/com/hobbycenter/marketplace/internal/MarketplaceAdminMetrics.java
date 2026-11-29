package com.hobbycenter.marketplace.internal;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminMetrics;

/** Disputas abiertas y anuncios activos. */
@Component
class MarketplaceAdminMetrics implements AdminMetrics {

	private final JdbcClient jdbc;

	MarketplaceAdminMetrics(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminMetric> metrics() {
		java.sql.Timestamp[] oldest = new java.sql.Timestamp[1];
		long disputes = jdbc.sql("SELECT count(*), min(disputed_at) FROM marketplace_transactions WHERE status = 'DISPUTED'")
			.query((rs, n) -> {
				oldest[0] = rs.getTimestamp(2);
				return rs.getLong(1);
			})
			.single();
		long listings = jdbc.sql("SELECT count(*) FROM marketplace_listings WHERE status = 'ACTIVE'")
			.query(Long.class)
			.single();
		return List.of(
				new AdminMetric("openDisputes", Group.ATTENTION, disputes, "gavel", "/admin/disputes",
						"marketplace.dispute.resolve", 30, oldest[0] == null ? null : oldest[0].toInstant()),
				new AdminMetric("activeListings", Group.ACTIVITY, listings, "storefront", "/marketplace", null, 40));
	}

}
