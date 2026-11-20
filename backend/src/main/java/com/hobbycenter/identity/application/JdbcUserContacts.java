package com.hobbycenter.identity.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.UserContacts;

/** {@link UserContacts}: solo cuentas ACTIVE con email verificado. */
@Component
class JdbcUserContacts implements UserContacts {

	private final JdbcClient jdbc;

	JdbcUserContacts(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Optional<Contact> contact(UUID userId) {
		return Optional.ofNullable(contacts(Set.of(userId)).get(userId));
	}

	@Override
	public Map<UUID, Contact> contacts(Collection<UUID> userIds) {
		Map<UUID, Contact> result = new HashMap<>();
		if (userIds.isEmpty()) {
			return result;
		}
		jdbc.sql("""
				SELECT u.id, u.email, u.username, p.display_name, COALESCE(s.language, 'es') AS language
				FROM users u JOIN profiles p ON p.user_id = u.id LEFT JOIN user_settings s ON s.user_id = u.id
				WHERE u.id IN (:ids) AND u.status = 'ACTIVE' AND u.deleted_at IS NULL AND u.email_verified_at IS NOT NULL
				""")
			.param("ids", userIds)
			.query((rs, n) -> result.put(rs.getObject("id", UUID.class),
					new Contact(rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("username"),
							rs.getString("display_name"), rs.getString("language"))))
			.list();
		return result;
	}

}
