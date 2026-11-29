package com.hobbycenter.marketplace.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminUserFacts;

/** Anuncios y ventas (ficha de la persona en el panel, ADR-089). */
@Component
class MarketplaceAdminUserFacts implements AdminUserFacts {

	private final JdbcClient jdbc;

	MarketplaceAdminUserFacts(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminUserFact> facts(UUID userId) {
		return List.of(
			new AdminUserFact("listings", count("""
					SELECT count(*) FROM marketplace_listings WHERE seller_id = :u
					""", userId), "sell", null, 50),
			new AdminUserFact("deals", count("""
					SELECT count(*) FROM marketplace_transactions WHERE (seller_id = :u OR buyer_id = :u) AND status = 'COMPLETED'
					""", userId), "handshake", null, 51));
	}

	private long count(String sql, UUID userId) {
		return jdbc.sql(sql).param("u", userId).query(Long.class).single();
	}

}
