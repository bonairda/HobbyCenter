package com.hobbycenter.marketplace.internal;

import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminTrends;
import com.hobbycenter.shared.admin.DailyCounts;

/** Anuncios publicados por día (tendencias del resumen de administración, ADR-087). */
@Component
class MarketplaceAdminTrends implements AdminTrends {

	private final JdbcClient jdbc;

	MarketplaceAdminTrends(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminTrend> trends(LocalDate from) {
		return List.of(
			new AdminTrend("listings", "sell", null, 50, DailyCounts.of(jdbc, """
					SELECT CAST(created_at AT TIME ZONE 'UTC' AS date) AS day, count(*) AS n FROM marketplace_listings WHERE created_at >= :from GROUP BY 1
					""", from)));
	}

}
