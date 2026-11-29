package com.hobbycenter.integration.internal;

import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminMetrics;

/** Importaciones fallidas (estado del sistema en el resumen de administración, ADR-087). */
@Component
class IntegrationAdminMetrics implements AdminMetrics {

	private final JdbcClient jdbc;

	IntegrationAdminMetrics(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminMetric> metrics() {
		List<AdminMetric> out = new ArrayList<>();
		long failed = jdbc.sql("SELECT count(*) FROM integration_jobs WHERE status = 'FAILED' AND created_at > now() - interval '7 days'")
			.query(Long.class)
			.single();
		out.add(new AdminMetric("failedImports7d", Group.SYSTEM, failed, "sync_problem", "/admin/integrations",
				"integration.manage", 30));
		return out;
	}

}
