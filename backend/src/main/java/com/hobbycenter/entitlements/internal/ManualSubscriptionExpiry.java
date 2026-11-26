package com.hobbycenter.entitlements.internal;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.shared.cluster.ClusterLock;

/**
 * Las suscripciones dadas a mano por administración ({@code provider = MANUAL}) terminan solas
 * en su fecha de fin: el usuario vuelve al plan gratuito sin perder datos. Las de Stripe las
 * termina su webhook.
 */
@Component
class ManualSubscriptionExpiry {

	private static final Logger log = LoggerFactory.getLogger(ManualSubscriptionExpiry.class);

	private final JdbcClient jdbc;

	private final EntitlementService entitlements;

	private final Clock clock;

	ManualSubscriptionExpiry(JdbcClient jdbc, EntitlementService entitlements, Clock clock) {
		this.jdbc = jdbc;
		this.entitlements = entitlements;
		this.clock = clock;
	}

	@Scheduled(cron = "${hobbycenter.entitlements.manual-expiry-cron:0 */10 * * * *}")
	public void expire() {
		ClusterLock.exclusively("entitlements.manual-expiry", Duration.ofMinutes(5), this::expireNow);
	}

	int expireNow() {
		List<UUID> users = jdbc.sql("""
				SELECT user_id FROM user_subscriptions
				WHERE status = 'ACTIVE' AND provider = 'MANUAL' AND ends_at IS NOT NULL AND ends_at <= :now
				""")
			.param("now", java.sql.Timestamp.from(clock.instant()))
			.query(UUID.class)
			.list();
		for (UUID user : users) {
			entitlements.changePlan(user, JdbcEntitlementService.DEFAULT_PLAN, null);
		}
		if (!users.isEmpty()) {
			log.info("Manual subscriptions expired: {}", users.size());
		}
		return users.size();
	}

}
