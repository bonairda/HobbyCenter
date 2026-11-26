package com.hobbycenter.moderation.internal;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminMetrics;

/** Reportes sin cerrar. */
@Component
class ModerationAdminMetrics implements AdminMetrics {

	private final JdbcClient jdbc;

	ModerationAdminMetrics(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminMetric> metrics() {
		long open = jdbc.sql("SELECT count(*) FROM reports WHERE status IN ('OPEN', 'IN_REVIEW')")
			.query(Long.class)
			.single();
		return List.of(new AdminMetric("openReports", Group.ATTENTION, open, "flag", "/admin/reports",
				"moderation.report.manage", 20));
	}

}
