package com.hobbycenter.identity.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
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
		return load(userIds, List.of("ACTIVE"));
	}

	@Override
	public Optional<Contact> accountContact(UUID userId) {
		return Optional.ofNullable(load(Set.of(userId), List.of("ACTIVE", "SUSPENDED")).get(userId));
	}

	private Map<UUID, Contact> load(Collection<UUID> userIds, List<String> statuses) {
		Map<UUID, Contact> result = new HashMap<>();
		if (userIds.isEmpty()) {
			return result;
		}
		jdbc.sql("""
				SELECT u.id, u.email, u.username, p.display_name, COALESCE(s.language, 'es') AS language
				FROM users u JOIN profiles p ON p.user_id = u.id LEFT JOIN user_settings s ON s.user_id = u.id
				WHERE u.id IN (:ids) AND u.status IN (:statuses) AND u.deleted_at IS NULL
				  AND u.email_verified_at IS NOT NULL
				""")
			.param("ids", userIds)
			.param("statuses", statuses)
			.query((rs, n) -> result.put(rs.getObject("id", UUID.class),
					new Contact(rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("username"),
							rs.getString("display_name"), rs.getString("language"))))
			.list();
		return result;
	}

}
