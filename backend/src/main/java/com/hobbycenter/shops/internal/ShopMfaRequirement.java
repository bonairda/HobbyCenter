package com.hobbycenter.shops.internal;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.security.MfaRequirement;

/** Quien forma parte del equipo de una tienda necesita la verificación en dos pasos (ADR-093). */
@Component
class ShopMfaRequirement implements MfaRequirement {

	private final JdbcClient jdbc;

	ShopMfaRequirement(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public boolean requiresMfa(UUID userId) {
		return jdbc.sql("SELECT count(*) > 0 FROM shop_members WHERE user_id = :u")
			.param("u", userId)
			.query(Boolean.class)
			.single();
	}

}
