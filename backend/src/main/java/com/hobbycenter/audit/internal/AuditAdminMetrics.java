package com.hobbycenter.audit.internal;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminMetrics;

/** Señales de seguridad sacadas de la auditoría. */
@Component
class AuditAdminMetrics implements AdminMetrics {

	private final JdbcClient jdbc;

	AuditAdminMetrics(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminMetric> metrics() {
		record Counts(long failed, long reused) {
		}
		Counts c = jdbc.sql("""
				SELECT count(*) FILTER (WHERE action = 'auth.login_failed' AND occurred_at > now() - interval '24 hours') AS failed,
				       count(*) FILTER (WHERE action = 'auth.refresh_token_reused' AND occurred_at > now() - interval '7 days') AS reused
				FROM audit_logs WHERE occurred_at > now() - interval '7 days'
				""").query(Counts.class).single();
		return List.of(
				new AdminMetric("failedLogins24h", Group.SECURITY, c.failed(), "lock_person",
						"/admin/audit?action=auth.login_failed", "audit.read", 10),
				new AdminMetric("tokenReuse7d", Group.SECURITY, c.reused(), "gpp_maybe",
						"/admin/audit?action=auth.refresh_token_reused", "audit.read", 20));
	}

}
