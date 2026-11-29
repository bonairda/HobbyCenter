package com.hobbycenter.shops.internal;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminMetrics;

/** Tiendas por verificar y tiendas activas (resumen de administración, ADR-072). */
@Component
class ShopsAdminMetrics implements AdminMetrics {

	private final JdbcClient jdbc;

	ShopsAdminMetrics(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminMetric> metrics() {
		record Counts(long pending, long active, java.sql.Timestamp oldest) {
		}
		Counts c = jdbc.sql("""
				SELECT count(*) FILTER (WHERE NOT verified AND status = 'ACTIVE') AS pending,
				       count(*) FILTER (WHERE status = 'ACTIVE') AS active,
				       min(created_at) FILTER (WHERE NOT verified AND status = 'ACTIVE') AS oldest
				FROM shops
				""").query(Counts.class).single();
		return List.of(
				new AdminMetric("shopsToVerify", Group.ATTENTION, c.pending(), "storefront", "/admin/shops?verified=false",
						"shop.moderate", 40, c.oldest() == null ? null : c.oldest().toInstant()),
				new AdminMetric("activeShops", Group.ACTIVITY, c.active(), "storefront", "/admin/shops", "shop.moderate",
						50));
	}

}
