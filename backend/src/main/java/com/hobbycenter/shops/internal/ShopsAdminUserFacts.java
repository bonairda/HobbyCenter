package com.hobbycenter.shops.internal;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.AdminUserFacts;

/** Tiendas en las que está (ficha de la persona en el panel, ADR-089). */
@Component
class ShopsAdminUserFacts implements AdminUserFacts {

	private final JdbcClient jdbc;

	ShopsAdminUserFacts(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<AdminUserFact> facts(UUID userId) {
		return List.of(
			new AdminUserFact("shops", count("""
					SELECT count(*) FROM shop_members WHERE user_id = :u
					""", userId), "storefront", null, 60));
	}

	private long count(String sql, UUID userId) {
		return jdbc.sql(sql).param("u", userId).query(Long.class).single();
	}

}
