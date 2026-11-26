package com.hobbycenter.identity.application;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminMetrics;

/** Usuarios activos, altas de la última semana y cuentas suspendidas. */
@Component
class IdentityAdminMetrics implements AdminMetrics {

	private final JdbcClient jdbc;

	IdentityAdminMetrics(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminMetric> metrics() {
		record Counts(long active, long newWeek, long suspended) {
		}
		Counts c = jdbc.sql("""
				SELECT count(*) FILTER (WHERE status = 'ACTIVE') AS active,
				       count(*) FILTER (WHERE status <> 'DELETED' AND created_at > now() - interval '7 days') AS new_week,
				       count(*) FILTER (WHERE status = 'SUSPENDED') AS suspended
				FROM users WHERE deleted_at IS NULL
				""").query(Counts.class).single();
		return List.of(
				new AdminMetric("activeUsers", Group.ACTIVITY, c.active(), "group", "/admin/users", "admin.user.read",
						10),
				new AdminMetric("newUsersWeek", Group.ACTIVITY, c.newWeek(), "person_add", "/admin/users",
						"admin.user.read", 11),
				new AdminMetric("suspendedUsers", Group.SECURITY, c.suspended(), "block", "/admin/users",
						"admin.user.read", 30));
	}

}
