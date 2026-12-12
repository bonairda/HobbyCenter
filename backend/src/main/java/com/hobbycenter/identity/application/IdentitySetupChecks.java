package com.hobbycenter.identity.application;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.config.OAuthProperties;
import com.hobbycenter.shared.admin.SetupChecks;

/**
 * Puesta en marcha (ADR-110): que haya administración, que tenga la verificación en dos pasos y,
 * opcionalmente, el inicio de sesión con Google.
 */
@Component
class IdentitySetupChecks implements SetupChecks {

	private final JdbcClient jdbc;

	private final OAuthProperties oauth;

	IdentitySetupChecks(JdbcClient jdbc, OAuthProperties oauth) {
		this.jdbc = jdbc;
		this.oauth = oauth;
	}

	@Override
	public List<SetupCheck> setupChecks() {
		// Cuentas activas con papel de administración y cuántas no tienen la verificación en dos pasos
		Long[] admins = jdbc.sql("""
				SELECT count(DISTINCT u.id), count(DISTINCT u.id) FILTER (WHERE m.confirmed_at IS NULL)
				FROM users u
				JOIN user_roles ur ON ur.user_id = u.id
				JOIN roles r ON r.id = ur.role_id AND r.code IN ('SUPER_ADMIN', 'ADMIN')
				LEFT JOIN user_mfa m ON m.user_id = u.id
				WHERE u.deleted_at IS NULL AND u.status = 'ACTIVE'
				""").query((rs, n) -> new Long[] { rs.getLong(1), rs.getLong(2) }).single();
		return List.of(
				new SetupCheck("admins", Level.REQUIRED, admins[0] > 0, "/admin/users", "admin.user.read", 10),
				new SetupCheck("adminMfa", Level.REQUIRED, admins[0] > 0 && admins[1] == 0, "/settings/security", null,
						11),
				new SetupCheck("google", Level.OPTIONAL, oauth.google() != null && oauth.google().configured(), null,
						"config.read", 60));
	}

}
