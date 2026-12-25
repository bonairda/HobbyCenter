package com.hobbycenter.messaging.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;
import com.hobbycenter.messaging.MessagingCatalog;

/**
 * Lo que Messaging ofrece a otros módulos: los mensajes reportados para moderación, los mensajes
 * de la persona en su descarga de datos y su retirada al anonimizar la cuenta.
 */
@Component
class MessagingSupport implements MessagingCatalog, PersonalDataContributor {

	private final JdbcClient jdbc;

	private final Clock clock;

	private final MessageItems items;

	MessagingSupport(JdbcClient jdbc, Clock clock, MessageItems items) {
		this.items = items;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@Override
	public Optional<MessageRef> message(UUID id) {
		return jdbc.sql("SELECT id, author_id, conversation_id, body, item_id FROM dm_messages WHERE id = :id")
			.param("id", id)
			.query((rs, n) -> new MessageRef(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
					rs.getObject(3, UUID.class), shown(rs.getString(4), rs.getObject(5, UUID.class)),
					"/messages/" + rs.getObject(3, UUID.class)))
			.optional();
	}

	/** Lo que ve moderación: el texto o, si solo llevaba un item, su título. */
	private String shown(String body, UUID itemId) {
		if (itemId == null || !body.isBlank()) {
			return DirectInboxSource.excerpt(body);
		}
		MessageItems.MessageItem item = items.find(List.of(itemId)).get(itemId);
		return item == null ? "" : item.title();
	}

	@Override
	public boolean participant(UUID messageId, UUID userId) {
		return jdbc.sql("""
				SELECT count(*) > 0 FROM dm_messages m JOIN dm_conversations c ON c.id = m.conversation_id
				WHERE m.id = :m AND (c.user_low = :u OR c.user_high = :u)
				""")
			.param("m", messageId)
			.param("u", userId)
			.query(Boolean.class)
			.single();
	}

	@Override
	@Transactional
	public void remove(UUID id) {
		jdbc.sql("UPDATE dm_messages SET deleted_at = :now, body = '', item_id = NULL WHERE id = :id AND deleted_at IS NULL")
			.param("id", id)
			.param("now", Timestamp.from(clock.instant()))
			.update();
	}

	@Override
	public String section() {
		return "directMessages";
	}

	/** Los mensajes que escribió la persona (no los de las demás). */
	@Override
	public Object export(UUID userId) {
		List<Map<String, Object>> rows = jdbc.sql("""
				SELECT conversation_id, body, created_at, item_id FROM dm_messages
				WHERE author_id = :u AND deleted_at IS NULL ORDER BY id
				""")
			.param("u", userId)
			.query((rs, n) -> Map.<String, Object>of("conversation", rs.getObject(1, UUID.class).toString(), "body",
					rs.getString(2), "createdAt", rs.getTimestamp(3).toInstant().toString(), "item",
					java.util.Objects.toString(rs.getObject(4), "")))
			.list();
		return rows;
	}

	/** Al anonimizar una cuenta, sus mensajes quedan como eliminados y sus lecturas se borran. */
	@ApplicationModuleListener
	void on(UserAnonymized e) {
		jdbc.sql("UPDATE dm_messages SET deleted_at = coalesce(deleted_at, now()), body = '', item_id = NULL WHERE author_id = :u")
			.param("u", e.userId())
			.update();
		jdbc.sql("DELETE FROM inbox_reads WHERE user_id = :u").param("u", e.userId()).update();
	}

}
