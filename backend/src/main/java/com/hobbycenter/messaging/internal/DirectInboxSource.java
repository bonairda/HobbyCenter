package com.hobbycenter.messaging.internal;

import java.util.List;
import java.util.UUID;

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

	DirectInboxSource(JdbcClient jdbc, SocialGraph graph) {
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
		return jdbc.sql("""
				SELECT c.id, CASE WHEN c.user_low = :u THEN c.user_high ELSE c.user_low END AS other,
				       m.author_id, CASE WHEN m.deleted_at IS NULL THEN m.body ELSE '' END AS body, m.created_at
				FROM dm_conversations c
				JOIN LATERAL (SELECT author_id, body, created_at, deleted_at FROM dm_messages
				              WHERE conversation_id = c.id ORDER BY id DESC LIMIT 1) m ON true
				WHERE c.user_low = :u OR c.user_high = :u
				ORDER BY c.last_message_at DESC LIMIT :limit
				""")
			.param("u", userId)
			.param("limit", limit)
			.query((rs, n) -> {
				UUID id = rs.getObject("id", UUID.class);
				return new InboxThread(SOURCE, id, null, rs.getObject("other", UUID.class), excerpt(rs.getString("body")),
						rs.getObject("author_id", UUID.class), rs.getTimestamp("created_at").toInstant(),
						"/messages/" + id, "chat");
			})
			.list()
			.stream()
			.filter(t -> !blocked.contains(t.otherUserId()))
			.toList();
	}

	static String excerpt(String body) {
		if (body == null) {
			return "";
		}
		String oneLine = body.replaceAll("\\s+", " ").strip();
		return oneLine.length() > 140 ? oneLine.substring(0, 139) + "…" : oneLine;
	}

}
