package com.hobbycenter.content.internal;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyContent;
import com.hobbycenter.shared.cache.ShortMemory;

/** Los hobbies con algún item publicado: los demás no salen en los menús (ADR-237). */
@Component
class PublishedHobbies implements HobbyContent {

	private final JdbcClient jdbc;

	/** Se pregunta al abrir la app y en cada hobby, y es igual para todos (ADR-310). */
	private final ShortMemory<String, Set<UUID>> memory;

	PublishedHobbies(JdbcClient jdbc, @Value("${hobbycenter.catalog.memory:1m}") Duration memory) {
		this.jdbc = jdbc;
		this.memory = new ShortMemory<>(memory);
	}

	@Override
	public Set<UUID> hobbiesWithItems() {
		return memory.get("", () -> Set.copyOf(jdbc.sql("""
				SELECT DISTINCT t.hobby_id FROM content_types t
				WHERE t.deleted_at IS NULL AND EXISTS (SELECT 1 FROM items i
				  WHERE i.content_type_id = t.id AND i.status = 'PUBLISHED' AND i.deleted_at IS NULL)
				""").query(UUID.class).list()));
	}

}
