package com.hobbycenter.messaging.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.inbox.InboxSource;
import com.hobbycenter.shared.inbox.InboxSource.InboxThread;
import com.hobbycenter.shared.web.ApiException;

/**
 * Bandeja única (ADR-094): junta los hilos de todas las {@link InboxSource} (mensajes directos,
 * compras del mercado y reservas), los ordena por el último mensaje y marca como no leídos los
 * que tienen un mensaje de otra persona posterior a la última vez que se abrieron.
 */
@Service
@Transactional(readOnly = true)
public class InboxService {

	static final int LIMIT = 100;

	private static final int SEARCH_LIMIT = 50;

	/** Hilo de la bandeja con su estado de lectura y la otra persona. */
	record Thread(InboxThread thread, PublicUser other, boolean unread) {
	}

	private final List<InboxSource> sources;

	private final JdbcClient jdbc;

	private final UserDirectory users;

	private final Clock clock;

	private final org.springframework.context.ApplicationEventPublisher events;

	InboxService(List<InboxSource> sources, JdbcClient jdbc, UserDirectory users, Clock clock,
			org.springframework.context.ApplicationEventPublisher events) {
		this.events = events;
		this.sources = sources;
		this.jdbc = jdbc;
		this.users = users;
		this.clock = clock;
	}

	/** Mensajes con ese texto en todas las conversaciones de la persona, los más nuevos primero (ADR-341). */
	List<Thread> search(UUID userId, String text) {
		String q = text == null ? "" : text.strip();
		if (q.length() < 2 || q.length() > 100) {
			throw ApiException.badRequest("validation", "q: 2-100 characters");
		}
		return people(sources.stream().flatMap(s -> s.search(userId, q, InboxSource.like(q), SEARCH_LIMIT).stream()), SEARCH_LIMIT,
				t -> false);
	}

	private List<Thread> people(java.util.stream.Stream<InboxThread> threads, int limit,
			java.util.function.Predicate<InboxThread> unread) {
		List<InboxThread> all = threads.sorted(Comparator.comparing(InboxThread::lastAt).reversed()).limit(limit).toList();
		Map<UUID, PublicUser> people = users.byIds(all.stream()
			.map(InboxThread::otherUserId)
			.filter(java.util.Objects::nonNull)
			.collect(Collectors.toSet()));
		return all.stream()
			.map(t -> new Thread(t, t.otherUserId() == null ? null : people.get(t.otherUserId()), unread.test(t)))
			.toList();
	}

	List<Thread> inbox(UUID userId, String source) {
		Map<String, Instant> reads = reads(userId);
		return people(sources.stream()
			.filter(s -> source == null || source.isBlank() || s.source().equals(source))
			.flatMap(s -> s.threads(userId, LIMIT).stream()), LIMIT, t -> unread(t, userId, reads));
	}

	/** Hilos con mensajes sin leer (para el contador de la cabecera). */
	long unreadCount(UUID userId) {
		Map<String, Instant> reads = reads(userId);
		return sources.stream()
			.flatMap(s -> s.threads(userId, LIMIT).stream())
			.filter(t -> unread(t, userId, reads))
			.count();
	}

	/** Al abrir un hilo del mercado o de una reserva (los directos se marcan al abrirlos aquí). */
	@Transactional
	public void read(UUID userId, String source, UUID threadId) {
		Set<String> known = sources.stream().map(InboxSource::source).collect(Collectors.toSet());
		if (!known.contains(source)) {
			throw ApiException.badRequest("validation", "Unknown source");
		}
		markRead(jdbc, userId, source, threadId, clock.instant());
		events.publishEvent(new com.hobbycenter.shared.inbox.InboxThreadRead(userId, source, threadId));
	}

	private static boolean unread(InboxThread t, UUID userId, Map<String, Instant> reads) {
		if (t.lastAuthorId() == null || t.lastAuthorId().equals(userId)) {
			return false;
		}
		Instant read = reads.get(t.source() + ":" + t.id());
		return read == null || t.lastAt().isAfter(read);
	}

	private Map<String, Instant> reads(UUID userId) {
		Map<String, Instant> map = new HashMap<>();
		jdbc.sql("SELECT source, thread_id, read_at FROM inbox_reads WHERE user_id = :u")
			.param("u", userId)
			.query((rs, n) -> map.put(rs.getString(1) + ":" + rs.getObject(2, UUID.class),
					rs.getTimestamp(3).toInstant()))
			.list();
		return map;
	}

	static void markRead(JdbcClient jdbc, UUID userId, String source, UUID threadId, Instant at) {
		jdbc.sql("""
				INSERT INTO inbox_reads (user_id, source, thread_id, read_at) VALUES (:u, :s, :t, :at)
				ON CONFLICT (user_id, source, thread_id) DO UPDATE SET read_at = GREATEST(inbox_reads.read_at, :at)
				""")
			.param("u", userId)
			.param("s", source)
			.param("t", threadId)
			.param("at", Timestamp.from(at))
			.update();
	}

	static Optional<Instant> readUpTo(JdbcClient jdbc, UUID userId, String source, UUID threadId) {
		return jdbc.sql("SELECT read_at FROM inbox_reads WHERE user_id = :u AND source = :s AND thread_id = :t")
			.param("u", userId)
			.param("s", source)
			.param("t", threadId)
			.query((rs, n) -> rs.getTimestamp(1).toInstant())
			.optional();
	}

}
