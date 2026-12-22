package com.hobbycenter.support.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.files.FileCatalog.FilePurpose;
import com.hobbycenter.identity.StaffDirectory;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.admin.AdminActionRecorded;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.safety.ContentGuard;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;
import com.hobbycenter.support.SupportEvents.StaffNews;
import com.hobbycenter.support.SupportEvents.SupportNeedsAttention;
import com.hobbycenter.support.SupportEvents.SupportReplied;
import com.hobbycenter.support.SupportEvents.SupportStatusChanged;
import com.hobbycenter.support.internal.SupportDtos.AdminSupportTicketRow;
import com.hobbycenter.support.internal.SupportDtos.AdminSupportTicketView;
import com.hobbycenter.support.internal.SupportDtos.CreateSupportTicketRequest;
import com.hobbycenter.support.internal.SupportDtos.SupportContext;
import com.hobbycenter.support.internal.SupportDtos.SupportKind;
import com.hobbycenter.support.internal.SupportDtos.SupportMessageView;
import com.hobbycenter.support.internal.SupportDtos.SupportStatus;
import com.hobbycenter.support.internal.SupportDtos.SupportTicketRow;
import com.hobbycenter.support.internal.SupportDtos.SupportTicketView;
import com.hobbycenter.support.internal.SupportDtos.UpdateSupportTicketRequest;

import tools.jackson.databind.json.JsonMapper;

/**
 * Solicitudes de la gente y su atención (ADR-122). Una idea solo la ven los demás cuando el equipo
 * la saca de «Nueva»: así nada se publica sin revisar. Cada cambio bloquea la fila de la solicitud.
 */
@Service
@Transactional
class SupportService {

	static final String MANAGE = "support.manage";

	static final int PER_DAY = 10;

	private static final String CLOSED = "('DONE', 'DECLINED')";

	private static final String PUBLIC_IDEA = "t.kind IN ('FEATURE', 'IMPROVEMENT') AND t.status <> 'NEW'";

	private static final String ROW = """
			SELECT t.*, (SELECT count(*) FROM support_votes v WHERE v.ticket_id = t.id) AS votes,
			       EXISTS (SELECT 1 FROM support_votes v WHERE v.ticket_id = t.id AND v.user_id = :me) AS voted
			FROM support_tickets t
			""";

	private final JdbcClient jdbc;

	private final UserDirectory users;

	private final StaffDirectory staff;

	private final FileCatalog files;

	private final ContentGuard guard;

	private final RateLimiter limiter;

	private final ApplicationEventPublisher events;

	private final JsonMapper json;

	private final Clock clock;

	SupportService(JdbcClient jdbc, UserDirectory users, StaffDirectory staff, FileCatalog files, ContentGuard guard,
			RateLimiter limiter, ApplicationEventPublisher events, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.users = users;
		this.staff = staff;
		this.files = files;
		this.guard = guard;
		this.limiter = limiter;
		this.events = events;
		this.json = json;
		this.clock = clock;
	}

	private record Ticket(UUID id, UUID userId, SupportKind kind, String title, String body, SupportStatus status,
			String note, List<UUID> images, String context, boolean awaitingStaff, long votes, boolean voted,
			Instant createdAt, Instant updatedAt) {

		boolean publicIdea() {
			return kind.idea() && status != SupportStatus.NEW;
		}

	}

	// --- Personas -------------------------------------------------------------------------------

	UUID create(UUID me, CreateSupportTicketRequest r) {
		String title = r.title().strip();
		String body = r.body().strip();
		guard.check(me, ContentGuard.Kind.SUPPORT, title + "\n" + body);
		if (!limiter.tryAcquire("support:" + me, PER_DAY, Duration.ofDays(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "support-limit", "Too many requests today");
		}
		List<UUID> images = r.imageIds() == null ? List.of() : r.imageIds().stream().distinct().toList();
		for (UUID image : images) {
			files.find(image)
				.filter(f -> f.purpose() == FilePurpose.SUPPORT && me.equals(f.ownerId()))
				.orElseThrow(() -> ApiException.badRequest("validation", "imageIds: unknown image"));
		}
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO support_tickets (id, user_id, kind, title, body, image_ids, context, created_at, updated_at)
				VALUES (:id, :u, :kind, :title, :body, CAST(:images AS jsonb), CAST(:context AS jsonb), :now, :now)
				""")
			.param("id", id)
			.param("u", me)
			.param("kind", r.kind().name())
			.param("title", title)
			.param("body", body)
			.param("images", json.writeValueAsString(images))
			.param("context", r.context() == null ? null : json.writeValueAsString(r.context()))
			.param("now", now())
			.update();
		needsAttention(me, id, title, StaffNews.OPENED, false);
		return id;
	}

	@Transactional(readOnly = true)
	PageResponse<SupportTicketRow> mine(UUID me, int page, int size) {
		return page("WHERE t.user_id = :me", "t.updated_at DESC", Map.of("me", me), page, size, t -> row(t, me));
	}

	/** Ideas revisadas, las más votadas primero (o las últimas). */
	@Transactional(readOnly = true)
	PageResponse<SupportTicketRow> ideas(UUID me, String q, SupportStatus status, boolean newest, int page, int size) {
		Map<String, Object> params = new HashMap<>(Map.of("me", me));
		String where = "WHERE " + PUBLIC_IDEA + search(q, params);
		if (status != null) {
			where += " AND t.status = :status";
			params.put("status", status.name());
		}
		// Sin filtro, lo ya hecho o descartado va al final
		String order = (status == null ? "t.status IN " + CLOSED + ", " : "") + (newest ? "" : "votes DESC, ")
				+ "t.created_at DESC";
		return page(where, order, params, page, size, t -> row(t, me));
	}

	@Transactional(readOnly = true)
	SupportTicketView view(UUID id, UUID me) {
		Ticket t = find(id, me);
		boolean own = me.equals(t.userId());
		if (!own && !t.publicIdea()) {
			throw ApiException.notFound("Support request");
		}
		return detail(t, me, own, false);
	}

	void vote(UUID id, UUID me, boolean on) {
		Ticket t = find(id, me);
		if (!t.publicIdea()) {
			throw ApiException.notFound("Support request");
		}
		if (on && t.status().closed()) {
			throw ApiException.unprocessable("support-closed", "This request is closed");
		}
		jdbc.sql(on ? "INSERT INTO support_votes (ticket_id, user_id) VALUES (:t, :u) ON CONFLICT DO NOTHING"
				: "DELETE FROM support_votes WHERE ticket_id = :t AND user_id = :u")
			.param("t", id)
			.param("u", me)
			.update();
	}

	/** Responde su autor; si le estaban esperando, vuelve a la cola del equipo. Cerrada, ya no se escribe. */
	void reply(UUID id, UUID me, String body) {
		Ticket t = open(own(id, me));
		String text = body.strip();
		guard.check(me, ContentGuard.Kind.SUPPORT, text);
		addMessage(id, me, false, text);
		jdbc.sql("UPDATE support_tickets SET awaiting_staff = true, status = :s, updated_at = :now WHERE id = :id")
			.param("s", (t.status() == SupportStatus.WAITING ? SupportStatus.REVIEWING : t.status()).name())
			.param("now", now())
			.param("id", id)
			.update();
		// Un aviso por tanda: si el equipo ya la tenía pendiente, no se repite
		needsAttention(me, id, t.title(), StaffNews.REPLIED, t.awaitingStaff());
	}

	/** «Ya está solucionado»: la cierra su autor. */
	void solve(UUID id, UUID me) {
		Ticket t = own(id, me);
		if (t.kind().idea()) {
			throw ApiException.unprocessable("support-kind", "Only bugs and help requests can be solved by their author");
		}
		if (t.status().closed()) {
			return;
		}
		jdbc.sql("""
				UPDATE support_tickets SET status = 'DONE', awaiting_staff = false, updated_at = :now, moved_at = :now,
				       moved_by = :me WHERE id = :id
				""").param("now", now()).param("me", me).param("id", id).update();
		needsAttention(me, id, t.title(), StaffNews.CLOSED, false);
	}

	// --- Equipo ---------------------------------------------------------------------------------

	/** Lo que espera al equipo primero (lo más antiguo delante) y después lo último que se movió. */
	@Transactional(readOnly = true)
	PageResponse<AdminSupportTicketRow> list(UUID me, SupportKind kind, boolean closed, String q, int page, int size) {
		Map<String, Object> params = new HashMap<>(Map.of("me", me));
		String where = "WHERE t.status " + (closed ? "IN " : "NOT IN ") + CLOSED + search(q, params);
		if (kind != null) {
			where += " AND t.kind = :kind";
			params.put("kind", kind.name());
		}
		PageResponse<Ticket> found = page(where,
				"t.awaiting_staff DESC, CASE WHEN t.awaiting_staff THEN t.updated_at END, t.updated_at DESC", params, page,
				size, t -> t);
		Map<UUID, PublicUser> people = users
			.byIds(found.content().stream().map(Ticket::userId).filter(Objects::nonNull).toList());
		return new PageResponse<>(found.content()
			.stream()
			.map(t -> new AdminSupportTicketRow(row(t, me), username(people, t.userId()), t.awaitingStaff()))
			.toList(), found.page(), found.size(), found.totalElements(), found.totalPages());
	}

	@Transactional(readOnly = true)
	AdminSupportTicketView adminView(UUID id, UUID me) {
		Ticket t = find(id, me);
		return new AdminSupportTicketView(detail(t, me, true, true),
				t.userId() == null ? null : users.byId(t.userId()).map(PublicUser::username).orElse(null),
				t.awaitingStaff(), t.context() == null ? null : json.readValue(t.context(), SupportContext.class));
	}

	void answer(UUID id, UUID me, String body) {
		Ticket t = open(locked(id, me));
		addMessage(id, me, true, body.strip());
		// Una idea nueva sigue sin publicarse hasta que se cambie su estado a propósito
		SupportStatus status = t.status() == SupportStatus.NEW && !t.kind().idea() ? SupportStatus.REVIEWING : t.status();
		jdbc.sql("UPDATE support_tickets SET awaiting_staff = false, status = :s, updated_at = :now WHERE id = :id")
			.param("s", status.name())
			.param("now", now())
			.param("id", id)
			.update();
		if (t.userId() != null && !t.userId().equals(me)) {
			events.publishEvent(new SupportReplied(t.userId(), id, t.title()));
		}
	}

	void update(UUID id, UUID me, UpdateSupportTicketRequest r) {
		Ticket t = locked(id, me);
		SupportKind kind = r.kind() == null ? t.kind() : r.kind();
		if (kind.idea() && !t.kind().idea()) {
			// Lo que se envió en privado no puede acabar publicado
			throw ApiException.unprocessable("support-kind", "A private request cannot become a public idea");
		}
		SupportStatus status = r.status() == null ? t.status() : r.status();
		String note = r.note() == null ? t.note() : r.note().isBlank() ? null : r.note().strip();
		boolean noted = note != null && !note.equals(t.note());
		boolean moved = status != t.status() || noted;
		jdbc.sql("""
				UPDATE support_tickets SET kind = :kind, status = :s, note = :note, awaiting_staff = :await, updated_at = :now,
				       moved_at = CASE WHEN :moved THEN :now ELSE moved_at END,
				       moved_by = CASE WHEN :moved THEN :me ELSE moved_by END
				WHERE id = :id
				""")
			.param("moved", moved)
			.param("me", me)
			.param("kind", kind.name())
			.param("s", status.name())
			.param("note", note)
			.param("await", status == t.status() && t.awaitingStaff())
			.param("now", now())
			.param("id", id)
			.update();
		if (status != t.status()) {
			Set<UUID> recipients = new HashSet<>();
			if (t.userId() != null) {
				recipients.add(t.userId());
			}
			if (status == SupportStatus.DONE && kind.idea()) {
				recipients.addAll(jdbc.sql("SELECT user_id FROM support_votes WHERE ticket_id = :t")
					.param("t", id)
					.query(UUID.class)
					.list());
			}
			recipients.remove(me);
			if (!recipients.isEmpty()) {
				events.publishEvent(new SupportStatusChanged(recipients, id, t.title(), status.name()));
			}
		}
		else if (noted && t.userId() != null && !t.userId().equals(me)) {
			// La respuesta visible también es una respuesta
			events.publishEvent(new SupportReplied(t.userId(), id, t.title()));
		}
		events.publishEvent(new AdminActionRecorded(me, "admin.support.updated", "SUPPORT_TICKET", id,
				Map.of("kind", kind.name(), "from", t.status().name(), "to", status.name())));
	}

	// --- Internos -------------------------------------------------------------------------------

	private void needsAttention(UUID author, UUID id, String title, StaffNews news, boolean repeated) {
		Set<UUID> team = new HashSet<>(staff.withPermission(MANAGE));
		team.remove(author);
		if (!team.isEmpty()) {
			events.publishEvent(new SupportNeedsAttention(team, id, title, news, repeated));
		}
	}

	private void addMessage(UUID ticket, UUID author, boolean fromStaff, String body) {
		jdbc.sql("""
				INSERT INTO support_messages (id, ticket_id, author_id, staff, body, created_at)
				VALUES (:id, :t, :a, :staff, :body, :now)
				""")
			.param("id", Ids.newId())
			.param("t", ticket)
			.param("a", author)
			.param("staff", fromStaff)
			.param("body", body)
			.param("now", now())
			.update();
	}

	private Ticket find(UUID id, UUID me) {
		return jdbc.sql(ROW + "WHERE t.id = :id")
			.param("me", me)
			.param("id", id)
			.query((rs, n) -> map(rs))
			.optional()
			.orElseThrow(() -> ApiException.notFound("Support request"));
	}

	private Ticket locked(UUID id, UUID me) {
		jdbc.sql("SELECT id FROM support_tickets WHERE id = :id FOR UPDATE")
			.param("id", id)
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Support request"));
		return find(id, me);
	}

	private Ticket own(UUID id, UUID me) {
		Ticket t = locked(id, me);
		if (!me.equals(t.userId())) {
			throw ApiException.notFound("Support request");
		}
		return t;
	}

	/** Cerrada no admite más mensajes: si sigue pasando, se abre otra (ADR-225). */
	private static Ticket open(Ticket t) {
		if (t.status().closed()) {
			throw ApiException.unprocessable("support-closed", "This request is closed");
		}
		return t;
	}

	private SupportTicketView detail(Ticket t, UUID me, boolean everything, boolean forStaff) {
		record Row(UUID id, UUID author, boolean staff, String body, Instant at) {
		}
		List<Row> rows = !everything ? List.of() : jdbc.sql("""
				SELECT id, author_id, staff, body, created_at FROM support_messages WHERE ticket_id = :t ORDER BY id
				""")
			.param("t", t.id())
			.query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("author_id", UUID.class),
					rs.getBoolean("staff"), rs.getString("body"), rs.getTimestamp("created_at").toInstant()))
			.list();
		Map<UUID, PublicUser> people = forStaff ? users.byIds(rows.stream().map(Row::author).distinct().toList())
				: Map.of();
		return new SupportTicketView(row(t, me), t.body(),
				everything ? t.images().stream().map(FileCatalog::url).toList() : List.of(),
				rows.stream()
					.map(m -> new SupportMessageView(m.id(), m.staff(), me.equals(m.author()),
							username(people, m.author()), m.body(), m.at()))
					.toList());
	}

	private static String username(Map<UUID, PublicUser> people, UUID id) {
		PublicUser u = id == null ? null : people.get(id);
		return u == null ? null : u.username();
	}

	private static SupportTicketRow row(Ticket t, UUID me) {
		String oneLine = t.body().replaceAll("\\s+", " ").strip();
		return new SupportTicketRow(t.id(), t.kind(), t.title(),
				oneLine.length() > 200 ? oneLine.substring(0, 199) + "…" : oneLine, t.status(), t.note(), t.votes(),
				t.voted(), me.equals(t.userId()), t.createdAt(), t.updatedAt());
	}

	private static String search(String q, Map<String, Object> params) {
		if (q == null || q.isBlank()) {
			return "";
		}
		params.put("q", "%" + q.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
		return " AND (t.title ILIKE :q OR t.body ILIKE :q)";
	}

	private <T> PageResponse<T> page(String where, String order, Map<String, Object> params, int page, int size,
			Function<Ticket, T> mapper) {
		int s = size <= 0 ? 20 : Math.min(size, 100);
		int p = Math.max(0, page);
		long total = jdbc.sql("SELECT count(*) FROM support_tickets t " + where)
			.params(params)
			.query(Long.class)
			.single();
		List<T> content = jdbc.sql(ROW + where + " ORDER BY " + order + ", t.id LIMIT :limit OFFSET :offset")
			.params(params)
			.param("limit", s)
			.param("offset", (long) p * s)
			.query((rs, n) -> mapper.apply(map(rs)))
			.list();
		return new PageResponse<>(content, p, s, total, (int) ((total + s - 1) / s));
	}

	private Ticket map(java.sql.ResultSet rs) throws java.sql.SQLException {
		return new Ticket(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
				SupportKind.valueOf(rs.getString("kind")), rs.getString("title"), rs.getString("body"),
				SupportStatus.valueOf(rs.getString("status")), rs.getString("note"),
				List.of(json.readValue(rs.getString("image_ids"), UUID[].class)), rs.getString("context"),
				rs.getBoolean("awaiting_staff"), rs.getLong("votes"), rs.getBoolean("voted"),
				rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant());
	}

	private Timestamp now() {
		return Timestamp.from(clock.instant());
	}

}
