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
		long disputes = jdbc.sql("SELECT count(*) FROM marketplace_transactions WHERE status = 'DISPUTED'")
			.query(Long.class)
			.single();
		long listings = jdbc.sql("SELECT count(*) FROM marketplace_listings WHERE status = 'ACTIVE'")
			.query(Long.class)
			.single();
		return List.of(
				new AdminMetric("openDisputes", Group.ATTENTION, disputes, "gavel", "/admin/disputes",
						"marketplace.dispute.resolve", 30),
				new AdminMetric("activeListings", Group.ACTIVITY, listings, "storefront", "/marketplace", null, 40));
	}

}
