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
		record Queue(long count, java.sql.Timestamp oldest) {
		}
		java.util.function.Function<Boolean, Queue> queue = automatic -> jdbc.sql("""
				SELECT count(*), min(created_at) FROM reports WHERE status IN ('OPEN', 'IN_REVIEW') AND automatic = :a
				""").param("a", automatic).query((rs, n) -> new Queue(rs.getLong(1), rs.getTimestamp(2))).single();
		Queue people = queue.apply(false);
		Queue preventive = queue.apply(true);
		return List.of(
				new AdminMetric("openReports", Group.ATTENTION, people.count(), "flag", "/admin/reports?origin=people",
						"moderation.report.manage", 20, people.oldest() == null ? null : people.oldest().toInstant()),
				new AdminMetric("preventiveReviews", Group.ATTENTION, preventive.count(), "shield",
						"/admin/reports?origin=automatic", "moderation.report.manage", 21,
						preventive.oldest() == null ? null : preventive.oldest().toInstant()));
	}

}
