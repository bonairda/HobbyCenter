package com.hobbycenter.identity.application;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Equipo sin la verificación en dos pasos (ADR-093): no puede entrar en el panel. */
@Component
class StaffWithoutMfa {

	private final JdbcClient jdbc;

	StaffWithoutMfa(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	List<UUID> ids() {
		return jdbc.sql("""
				SELECT DISTINCT u.id FROM users u
				JOIN user_roles ur ON ur.user_id = u.id
				JOIN role_permissions rp ON rp.role_id = ur.role_id
				JOIN permissions p ON p.id = rp.permission_id AND p.code = 'admin.access'
				WHERE u.deleted_at IS NULL AND u.status = 'ACTIVE'
				  AND NOT EXISTS (SELECT 1 FROM user_mfa m WHERE m.user_id = u.id AND m.confirmed_at IS NOT NULL)
				""").query(UUID.class).list();
	}

}
