package com.hobbycenter.notification.internal;

import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminMetrics;

/** Entregas de avisos fallidas y atascadas (estado del sistema en el resumen de administración, ADR-087). */
@Component
class NotificationAdminMetrics implements AdminMetrics {

	private final JdbcClient jdbc;

	NotificationAdminMetrics(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminMetric> metrics() {
		List<AdminMetric> out = new ArrayList<>();
		long failed = jdbc.sql("SELECT count(*) FROM notification_deliveries WHERE status = 'FAILED' AND created_at > now() - interval '24 hours'")
			.query(Long.class)
			.single();
		// Pendientes que deberían haber salido hace más de 15 minutos: la cola no avanza
		long stuck = jdbc.sql("SELECT count(*) FROM notification_deliveries WHERE status = 'PENDING' AND next_attempt_at < now() - interval '15 minutes'")
			.query(Long.class)
			.single();
		out.add(new AdminMetric("failedDeliveries24h", Group.SYSTEM, failed, "notifications_off", "/admin/notifications",
				"config.read", 10));
		out.add(new AdminMetric("stuckDeliveries", Group.SYSTEM, stuck, "schedule_send", "/admin/notifications",
				"config.read", 20));
		return out;
	}

}
