package com.hobbycenter.identity.application;

import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminTrends;
import com.hobbycenter.shared.admin.DailyCounts;

/** Altas de cuentas por día (tendencias del resumen de administración, ADR-087). */
@Component
class IdentityAdminTrends implements AdminTrends {

	private final JdbcClient jdbc;

	IdentityAdminTrends(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminTrend> trends(LocalDate from) {
		return List.of(
			new AdminTrend("signups", "person_add", "admin.user.read", 10, DailyCounts.of(jdbc, """
					SELECT CAST(created_at AT TIME ZONE 'UTC' AS date) AS day, count(*) AS n FROM users WHERE created_at >= :from GROUP BY 1
					""", from)));
	}

}
