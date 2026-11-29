package com.hobbycenter.ai.internal;

import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminMetrics;

/** Gasto de la IA del mes frente a su presupuesto (estado del sistema en el resumen de administración, ADR-087). */
@Component
class AiAdminMetrics implements AdminMetrics {

	private final JdbcClient jdbc;

	AiAdminMetrics(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminMetric> metrics() {
		List<AdminMetric> out = new ArrayList<>();
		// Porcentaje del presupuesto mensual gastado; sin presupuesto, no se muestra
		Integer percent = jdbc.sql("""
				SELECT CAST(round(100 * coalesce((SELECT sum(cost_usd) FROM ai_usage
				                                  WHERE created_at >= date_trunc('month', now())), 0) / s.monthly_budget_usd) AS int)
				FROM ai_settings s WHERE s.monthly_budget_usd > 0
				""").query(Integer.class).optional().orElse(null);
		if (percent != null) {
			out.add(new AdminMetric("aiBudgetPercent", Group.SYSTEM, percent, "auto_awesome", "/admin/ai", "ai.manage", 40));
		}
		return out;
	}

}
