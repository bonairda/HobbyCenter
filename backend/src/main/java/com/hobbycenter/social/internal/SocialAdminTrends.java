package com.hobbycenter.social.internal;

import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminTrends;
import com.hobbycenter.shared.admin.DailyCounts;

/** Actividad de la gente por día (tendencias del resumen de administración, ADR-087). */
@Component
class SocialAdminTrends implements AdminTrends {

	private final JdbcClient jdbc;

	SocialAdminTrends(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminTrend> trends(LocalDate from) {
		return List.of(
			new AdminTrend("activities", "dynamic_feed", null, 40, DailyCounts.of(jdbc, """
					SELECT CAST(created_at AT TIME ZONE 'UTC' AS date) AS day, count(*) AS n FROM activities WHERE created_at >= :from GROUP BY 1
					""", from)));
	}

}
