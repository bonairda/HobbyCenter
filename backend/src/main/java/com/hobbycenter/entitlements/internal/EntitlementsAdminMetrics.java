package com.hobbycenter.entitlements.internal;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminMetrics;

/** Suscripciones de pago vigentes. */
@Component
class EntitlementsAdminMetrics implements AdminMetrics {

	private final JdbcClient jdbc;

	EntitlementsAdminMetrics(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminMetric> metrics() {
		long premium = jdbc.sql("""
				SELECT count(*) FROM user_subscriptions s JOIN plans p ON p.id = s.plan_id
				WHERE s.status = 'ACTIVE' AND p.code <> 'FREE' AND (s.ends_at IS NULL OR s.ends_at > now())
				""").query(Long.class).single();
		return List.of(new AdminMetric("premiumUsers", Group.ACTIVITY, premium, "workspace_premium", "/admin/billing",
				"admin.billing.read", 20));
	}

}
