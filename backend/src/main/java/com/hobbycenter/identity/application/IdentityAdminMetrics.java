package com.hobbycenter.identity.application;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminMetrics;

/** Usuarios activos, altas de la última semana, cuentas suspendidas y equipo sin verificación en dos pasos. */
@Component
class IdentityAdminMetrics implements AdminMetrics {

	private final JdbcClient jdbc;

	private final StaffWithoutMfa staffWithoutMfa;

	IdentityAdminMetrics(JdbcClient jdbc, StaffWithoutMfa staffWithoutMfa) {
		this.jdbc = jdbc;
		this.staffWithoutMfa = staffWithoutMfa;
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
				new AdminMetric("suspendedUsers", Group.SECURITY, c.suspended(), "block",
						"/admin/users?status=SUSPENDED", "admin.user.read", 30),
				new AdminMetric("staffWithoutMfa", Group.SECURITY, staffWithoutMfa.ids().size(),
						"phonelink_lock", "/admin/users?staffWithoutMfa=true", "admin.user.read", 31));
	}

}
