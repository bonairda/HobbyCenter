package com.hobbycenter.entitlements.internal;

import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminTrends;
import com.hobbycenter.shared.admin.DailyCounts;

/** Suscripciones de pago nuevas por día (tendencias del resumen de administración, ADR-087). */
@Component
class EntitlementsAdminTrends implements AdminTrends {

	private final JdbcClient jdbc;

	EntitlementsAdminTrends(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminTrend> trends(LocalDate from) {
		return List.of(
			new AdminTrend("paidSubscriptions", "workspace_premium", "admin.billing.read", 60, DailyCounts.of(jdbc, """
					SELECT CAST(started_at AT TIME ZONE 'UTC' AS date) AS day, count(*) AS n FROM user_subscriptions WHERE started_at >= :from AND provider = 'STRIPE' GROUP BY 1
					""", from)));
	}

}
