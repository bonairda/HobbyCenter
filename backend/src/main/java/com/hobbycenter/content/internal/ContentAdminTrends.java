package com.hobbycenter.content.internal;

import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminTrends;
import com.hobbycenter.shared.admin.DailyCounts;

/** Items añadidos al catálogo por día (tendencias del resumen de administración, ADR-087). */
@Component
class ContentAdminTrends implements AdminTrends {

	private final JdbcClient jdbc;

	ContentAdminTrends(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminTrend> trends(LocalDate from) {
		return List.of(
			new AdminTrend("itemsPublished", "category", null, 20, DailyCounts.of(jdbc, """
					SELECT CAST(created_at AT TIME ZONE 'UTC' AS date) AS day, count(*) AS n FROM items WHERE created_at >= :from AND status = 'PUBLISHED' AND deleted_at IS NULL GROUP BY 1
					""", from)));
	}

}
