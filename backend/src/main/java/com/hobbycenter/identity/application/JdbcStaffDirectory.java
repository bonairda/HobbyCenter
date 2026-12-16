package com.hobbycenter.identity.application;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.StaffDirectory;

/** {@link StaffDirectory} con los papeles y permisos de Identity. */
@Component
class JdbcStaffDirectory implements StaffDirectory {

	private final JdbcClient jdbc;

	JdbcStaffDirectory(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Set<UUID> withPermission(String permission) {
		return new HashSet<>(jdbc.sql("""
				SELECT DISTINCT u.id FROM users u
				JOIN user_roles ur ON ur.user_id = u.id
				JOIN role_permissions rp ON rp.role_id = ur.role_id
				JOIN permissions p ON p.id = rp.permission_id AND p.code = :p
				WHERE u.deleted_at IS NULL AND u.status = 'ACTIVE'
				""").param("p", permission).query(UUID.class).list());
	}

}
