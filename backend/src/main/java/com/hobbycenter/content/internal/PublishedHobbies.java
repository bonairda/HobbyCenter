package com.hobbycenter.content.internal;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyContent;

/** Los hobbies con algún item publicado: los demás no salen en los menús (ADR-237). */
@Component
class PublishedHobbies implements HobbyContent {

	private final JdbcClient jdbc;

	PublishedHobbies(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Set<UUID> hobbiesWithItems() {
		return new HashSet<>(jdbc.sql("""
				SELECT DISTINCT t.hobby_id FROM content_types t
				WHERE t.deleted_at IS NULL AND EXISTS (SELECT 1 FROM items i
				  WHERE i.content_type_id = t.id AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL)
				""").query(UUID.class).list());
	}

}
