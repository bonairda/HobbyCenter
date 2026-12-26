package com.hobbycenter.messaging.internal;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.shared.inbox.InboxSource;

/** Conversaciones directas en la bandeja (sin las de personas bloqueadas). */
@Component
class DirectInboxSource implements InboxSource {

	static final String SOURCE = "DIRECT";

	private final JdbcClient jdbc;

	private final SocialGraph graph;

	private final MessageItems items;

	/** Hilo con el item del último mensaje, si no llevaba texto. */
	private record Row(InboxThread thread, UUID itemId) {
	}

	DirectInboxSource(JdbcClient jdbc, SocialGraph graph, MessageItems items) {
		this.items = items;
		this.jdbc = jdbc;
		this.graph = graph;
	}

	@Override
	public String source() {
		return SOURCE;
	}

	@Override
	public List<InboxThread> threads(UUID userId, int limit) {
		var blocked = graph.blockedEitherWay(userId);
		List<Row> rows = jdbc.sql("""
				SELECT c.id, CASE WHEN c.user_low = :u THEN c.user_high ELSE c.user_low END AS other,
				       m.author_id, CASE WHEN m.deleted_at IS NULL THEN m.body ELSE '' END AS body, m.created_at,
				       CASE WHEN m.body = '' AND m.deleted_at IS NULL THEN m.item_id END AS item_id
				FROM dm_conversations c
				JOIN LATERAL (SELECT author_id, body, created_at, deleted_at, item_id FROM dm_messages
				              WHERE conversation_id = c.id ORDER BY id DESC LIMIT 1) m ON true
				WHERE c.user_low = :u OR c.user_high = :u
				ORDER BY c.last_message_at DESC LIMIT :limit
				""")
			.param("u", userId)
			.param("limit", limit)
			.query((rs, n) -> {
				UUID id = rs.getObject("id", UUID.class);
				return new Row(new InboxThread(SOURCE, id, null, rs.getObject("other", UUID.class), excerpt(rs.getString("body")),
						rs.getObject("author_id", UUID.class), rs.getTimestamp("created_at").toInstant(),
						"/messages/" + id, "chat"), rs.getObject("item_id", UUID.class));
			})
			.list()
			.stream()
			.filter(r -> !blocked.contains(r.thread().otherUserId()))
			.toList();
		Map<UUID, MessageItems.MessageItem> found = items
			.find(rows.stream().map(Row::itemId).filter(Objects::nonNull).collect(Collectors.toSet()));
		return rows.stream().map(r -> {
			MessageItems.MessageItem item = r.itemId() == null ? null : found.get(r.itemId());
			InboxThread t = r.thread();
			return item == null ? t
					: new InboxThread(t.source(), t.id(), t.title(), t.otherUserId(), item.title(), t.lastAuthorId(),
							t.lastAt(), t.route(), t.icon());
		}).toList();
	}

	@Override
	public List<InboxThread> search(UUID userId, String text, String like, int limit) {
		var blocked = graph.blockedEitherWay(userId);
		return jdbc.sql("""
				SELECT c.id, CASE WHEN c.user_low = :u THEN c.user_high ELSE c.user_low END AS other, m.id AS message,
				       m.author_id, m.body, m.created_at
				FROM dm_conversations c JOIN dm_messages m ON m.conversation_id = c.id
				WHERE (c.user_low = :u OR c.user_high = :u) AND m.deleted_at IS NULL
				  AND hc_unaccent(lower(m.body)) LIKE hc_unaccent(:q)
				ORDER BY m.id DESC LIMIT :limit
				""").param("u", userId).param("q", like).param("limit", limit).query((rs, n) -> {
			UUID id = rs.getObject("id", UUID.class);
			return new InboxThread(SOURCE, id, null, rs.getObject("other", UUID.class),
					InboxSource.around(rs.getString("body"), text), rs.getObject("author_id", UUID.class),
					rs.getTimestamp("created_at").toInstant(),
					"/messages/" + id + "?m=" + rs.getObject("message", UUID.class), "chat");
		}).list().stream().filter(t -> !blocked.contains(t.otherUserId())).toList();
	}

	static String excerpt(String body) {
		if (body == null) {
			return "";
		}
		String oneLine = body.replaceAll("\\s+", " ").strip();
		return oneLine.length() > 140 ? oneLine.substring(0, 139) + "…" : oneLine;
	}

}
