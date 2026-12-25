package com.hobbycenter.messaging.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.messaging.MessagingEvents.DirectMessageSent;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.safety.ContentGuard;
import com.hobbycenter.shared.web.ApiException;

/**
 * Mensajes directos entre dos personas (ADR-094). Una conversación por pareja. Empezarla depende
 * de lo que la otra persona permita en su privacidad (todos, a quien sigue, amigos o nadie); una
 * vez empezada, las dos pueden responder salvo que haya un bloqueo. Todo texto pasa por el
 * antispam ({@link ContentGuard}) y nadie empieza más de 20 conversaciones al día.
 */
@Service
@Transactional
public class DirectMessageService {

	static final int MAX_BODY = 2000;

	static final int NEW_CONVERSATIONS_PER_DAY = 20;

	static final int PAGE = 50;

	static final String DELETED = "";

	/** @param itemId item enviado, @param replyTo mensaje al que responde (ADR-313) */
	record Message(UUID id, UUID authorId, String body, Instant createdAt, boolean deleted, UUID itemId,
			Quoted replyTo) {
	}

	/** El mensaje al que se responde, resumido. */
	record Quoted(UUID id, UUID authorId, String excerpt, boolean deleted, UUID itemId) {
	}

	/** Lo que se manda: texto, un item o las dos cosas. */
	record Draft(String body, UUID itemId, UUID replyTo) {
	}

	/** Conversación vista por una de sus personas. */
	record Conversation(UUID id, PublicUser other, boolean canReply, String blockedReason, List<Message> messages,
			boolean hasMore) {
	}

	/** ¿Puede {@code viewer} escribir a {@code other}? Con la conversación si ya existe. */
	record Availability(PublicUser other, boolean allowed, String reason, UUID conversationId) {
	}

	private final JdbcClient jdbc;

	private final UserDirectory users;

	private final SocialGraph graph;

	private final MessageItems items;

	private final ContentGuard guard;

	private final RateLimiter limiter;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	DirectMessageService(JdbcClient jdbc, UserDirectory users, SocialGraph graph, MessageItems items, ContentGuard guard,
			RateLimiter limiter, ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.users = users;
		this.graph = graph;
		this.items = items;
		this.guard = guard;
		this.limiter = limiter;
		this.events = events;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	Availability availability(UUID viewer, String username) {
		PublicUser other = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		Optional<UUID> existing = find(viewer, other.id());
		String reason = reasonNotAllowed(viewer, other, existing.isPresent());
		return new Availability(other, reason == null, reason, existing.orElse(null));
	}

	/**
	 * Escribe a una persona: abre la conversación si no existía (con las reglas de su privacidad)
	 * o sigue la que ya tenían.
	 */
	UUID send(UUID authorId, String username, Draft draft) {
		PublicUser other = users.byUsername(username).orElseThrow(() -> ApiException.notFound("User"));
		Optional<UUID> existing = find(authorId, other.id());
		String reason = reasonNotAllowed(authorId, other, existing.isPresent());
		if (reason != null) {
			throw ApiException.forbidden(reason, "You cannot message this person");
		}
		Draft checked = checked(draft, existing.orElse(null));
		UUID conversation = existing.orElseGet(() -> {
			if (!limiter.tryAcquire("dm-start:" + authorId, NEW_CONVERSATIONS_PER_DAY, Duration.ofDays(1))) {
				throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited",
						"Too many new conversations today");
			}
			return create(authorId, other.id());
		});
		post(conversation, authorId, other.id(), checked);
		return conversation;
	}

	/** Responde en una conversación propia. */
	Message reply(UUID conversationId, UUID authorId, Draft draft) {
		UUID other = otherOf(conversationId, authorId);
		if (graph.blocked(authorId, other) || users.byId(other).isEmpty()) {
			throw ApiException.forbidden("user-blocked", "You cannot message this person");
		}
		return post(conversationId, authorId, other, checked(draft, conversationId));
	}

	/**
	 * Mensajes de la conversación (los 50 anteriores a {@code before}, o los últimos), del más
	 * antiguo al más reciente. Abrirla la marca como leída.
	 */
	Conversation conversation(UUID conversationId, UUID viewer, UUID before) {
		UUID otherId = otherOf(conversationId, viewer);
		PublicUser other = users.byId(otherId).orElse(null);
		var query = jdbc.sql("""
				SELECT m.id, m.author_id, m.body, m.created_at, m.deleted_at IS NOT NULL AS deleted, m.item_id,
				       q.id AS q_id, q.author_id AS q_author, q.body AS q_body, q.deleted_at IS NOT NULL AS q_deleted,
				       q.item_id AS q_item
				FROM dm_messages m LEFT JOIN dm_messages q ON q.id = m.reply_to
				WHERE m.conversation_id = :c""" + (before == null ? "" : " AND m.id < :before")
				+ " ORDER BY m.id DESC LIMIT :limit")
			.param("c", conversationId);
		if (before != null) {
			query = query.param("before", before);
		}
		List<Message> rows = new ArrayList<>(query
			.param("limit", PAGE + 1)
			.query((rs, n) -> {
				boolean deleted = rs.getBoolean("deleted");
				return new Message(rs.getObject("id", UUID.class), rs.getObject("author_id", UUID.class),
						deleted ? DELETED : rs.getString("body"), rs.getTimestamp("created_at").toInstant(), deleted,
						deleted ? null : rs.getObject("item_id", UUID.class), deleted ? null : quoted(rs));
			})
			.list());
		boolean hasMore = rows.size() > PAGE;
		if (hasMore) {
			rows.removeLast();
		}
		Collections.reverse(rows);
		if (before == null) {
			markRead(viewer, conversationId);
		}
		String blocked = other == null ? "user-not-found" : graph.blocked(viewer, otherId) ? "user-blocked" : null;
		return new Conversation(conversationId, other, blocked == null, blocked, rows, hasMore);
	}

	/** Borra un mensaje propio (queda «mensaje eliminado»). */
	void deleteOwn(UUID messageId, UUID userId) {
		int n = jdbc.sql("UPDATE dm_messages SET deleted_at = :now, body = '', item_id = NULL WHERE id = :id AND author_id = :u AND deleted_at IS NULL")
			.param("now", Timestamp.from(clock.instant()))
			.param("id", messageId)
			.param("u", userId)
			.update();
		if (n == 0) {
			throw ApiException.notFound("Message");
		}
	}

	void markRead(UUID userId, UUID conversationId) {
		InboxService.markRead(jdbc, userId, DirectInboxSource.SOURCE, conversationId, clock.instant());
		events.publishEvent(
				new com.hobbycenter.shared.inbox.InboxThreadRead(userId, DirectInboxSource.SOURCE, conversationId));
	}

	// --- Internos -----------------------------------------------------------------------

	/** Motivo por el que no se puede escribir (código de error) o null. */
	private String reasonNotAllowed(UUID from, PublicUser to, boolean conversationExists) {
		if (from.equals(to.id())) {
			throw ApiException.unprocessable("cannot-target-self", "You cannot message yourself");
		}
		if (graph.blocked(from, to.id())) {
			return "user-blocked";
		}
		if (conversationExists) {
			return null;
		}
		return switch (to.messages()) {
			case "NOBODY" -> "messages-closed";
			case "FRIENDS" -> graph.areFriends(from, to.id()) ? null : "messages-friends-only";
			case "FOLLOWING" -> graph.following(to.id()).contains(from) ? null : "messages-following-only";
			default -> null;
		};
	}

	private Optional<UUID> find(UUID a, UUID b) {
		UUID low = a.compareTo(b) < 0 ? a : b;
		UUID high = a.compareTo(b) < 0 ? b : a;
		return jdbc.sql("SELECT id FROM dm_conversations WHERE user_low = :l AND user_high = :h")
			.param("l", low)
			.param("h", high)
			.query(UUID.class)
			.optional();
	}

	private UUID create(UUID from, UUID to) {
		UUID low = from.compareTo(to) < 0 ? from : to;
		UUID high = from.compareTo(to) < 0 ? to : from;
		Instant now = clock.instant();
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO dm_conversations (id, user_low, user_high, started_by, last_message_at, created_at)
				VALUES (:id, :l, :h, :s, :now, :now) ON CONFLICT (user_low, user_high) DO NOTHING
				""")
			.param("id", id)
			.param("l", low)
			.param("h", high)
			.param("s", from)
			.param("now", Timestamp.from(now))
			.update();
		return find(from, to).orElseThrow();
	}

	private Message post(UUID conversationId, UUID authorId, UUID recipientId, Draft draft) {
		String text = draft.body();
		guard.check(authorId, ContentGuard.Kind.MESSAGE, text);
		Instant now = clock.instant();
		UUID id = Ids.newId();
		// Un aviso por tanda: si quien recibe ya había leído todo (o es el primer mensaje)
		Optional<Instant> lastAt = lastMessageAt(conversationId);
		Optional<Instant> read = InboxService.readUpTo(jdbc, recipientId, DirectInboxSource.SOURCE, conversationId);
		boolean recipientUpToDate = lastAt.isEmpty() || read.map(r -> !lastAt.get().isAfter(r)).orElse(false);
		jdbc.sql("""
				INSERT INTO dm_messages (id, conversation_id, author_id, body, item_id, reply_to, created_at)
				VALUES (:id, :c, :a, :b, :item, :reply, :now)
				""")
			.param("id", id)
			.param("c", conversationId)
			.param("a", authorId)
			.param("b", text)
			.param("item", draft.itemId(), java.sql.Types.OTHER)
			.param("reply", draft.replyTo(), java.sql.Types.OTHER)
			.param("now", Timestamp.from(now))
			.update();
		jdbc.sql("UPDATE dm_conversations SET last_message_at = :now WHERE id = :c")
			.param("c", conversationId)
			.param("now", Timestamp.from(now))
			.update();
		markRead(authorId, conversationId);
		guard.published(authorId, ContentGuard.Kind.MESSAGE, id, text);
		if (recipientUpToDate) {
			events.publishEvent(new DirectMessageSent(recipientId, authorId, conversationId, id));
		}
		return new Message(id, authorId, text, now, false, draft.itemId(), quoted(draft.replyTo()));
	}

	/** Fecha del último mensaje de la conversación (vacío si aún no tiene). */
	private Optional<Instant> lastMessageAt(UUID conversationId) {
		return jdbc.sql("SELECT max(created_at) FROM dm_messages WHERE conversation_id = :c")
			.param("c", conversationId)
			.query((rs, n) -> rs.getTimestamp(1))
			.optional()
			.filter(java.util.Objects::nonNull)
			.map(Timestamp::toInstant);
	}

	/** La otra persona de la conversación; 404 si {@code userId} no forma parte de ella. */
	UUID otherOf(UUID conversationId, UUID userId) {
		return jdbc.sql("SELECT user_low, user_high FROM dm_conversations WHERE id = :c")
			.param("c", conversationId)
			.query((rs, n) -> Map.entry(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
			.optional()
			.filter(e -> e.getKey().equals(userId) || e.getValue().equals(userId))
			.map(e -> e.getKey().equals(userId) ? e.getValue() : e.getKey())
			.orElseThrow(() -> ApiException.notFound("Conversation"));
	}

	/** Texto o item (o los dos), y solo se responde a un mensaje de la misma conversación. */
	private Draft checked(Draft draft, UUID conversationId) {
		String text = draft.body() == null ? "" : draft.body().strip();
		if ((text.isEmpty() && draft.itemId() == null) || text.length() > MAX_BODY) {
			throw ApiException.badRequest("validation", "body: 1-2000 characters, or an item");
		}
		if (draft.itemId() != null && items.find(List.of(draft.itemId())).isEmpty()) {
			throw ApiException.notFound("Item");
		}
		if (draft.replyTo() != null && (conversationId == null || !contains(conversationId, draft.replyTo()))) {
			throw ApiException.notFound("Message");
		}
		return new Draft(text, draft.itemId(), draft.replyTo());
	}

	private boolean contains(UUID conversationId, UUID messageId) {
		return jdbc.sql("SELECT count(*) > 0 FROM dm_messages WHERE id = :id AND conversation_id = :c")
			.param("id", messageId)
			.param("c", conversationId)
			.query(Boolean.class)
			.single();
	}

	private Quoted quoted(UUID messageId) {
		if (messageId == null) {
			return null;
		}
		return jdbc.sql("""
				SELECT id AS q_id, author_id AS q_author, body AS q_body, deleted_at IS NOT NULL AS q_deleted,
				       item_id AS q_item FROM dm_messages WHERE id = :id
				""").param("id", messageId).query((rs, n) -> quoted(rs)).single();
	}

	private static Quoted quoted(java.sql.ResultSet rs) throws java.sql.SQLException {
		UUID id = rs.getObject("q_id", UUID.class);
		return id == null ? null
				: new Quoted(id, rs.getObject("q_author", UUID.class), DirectInboxSource.excerpt(rs.getString("q_body")),
						rs.getBoolean("q_deleted"), rs.getObject("q_item", UUID.class));
	}

}
