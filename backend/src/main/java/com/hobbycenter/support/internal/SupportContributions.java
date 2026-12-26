package com.hobbycenter.support.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.StaffDirectory;
import com.hobbycenter.shared.i18n.I18n;
import com.hobbycenter.support.internal.SupportDtos.SupportStatus;
import com.hobbycenter.files.FileReferences;
import com.hobbycenter.identity.PersonalDataContributor;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;
import com.hobbycenter.shared.admin.AdminMetrics;
import com.hobbycenter.shared.admin.AdminUserFacts;
import com.hobbycenter.shared.inbox.InboxSource;

/**
 * Lo que Support da a los demás módulos: las conversaciones en la bandeja de mensajes, la cola del
 * panel, la ficha de la persona, sus datos personales y las capturas en uso.
 */
@Component
class SupportContributions
		implements InboxSource, AdminMetrics, AdminUserFacts, FileReferences, PersonalDataContributor {

	private static final String LAST = """
			SELECT t.id, t.user_id, t.title, t.body, t.status, t.note, t.created_at, t.moved_at, t.moved_by,
			       m.author_id, m.body AS said, m.created_at AS said_at
			FROM support_tickets t
			LEFT JOIN LATERAL (SELECT author_id, body, created_at FROM support_messages WHERE ticket_id = t.id
			                   ORDER BY id DESC LIMIT 1) m ON true
			""";

	private final JdbcClient jdbc;

	private final StaffDirectory staff;

	SupportContributions(JdbcClient jdbc, StaffDirectory staff) {
		this.jdbc = jdbc;
		this.staff = staff;
	}

	@Override
	public String source() {
		return "SUPPORT";
	}

	/**
	 * Las propias con alguna respuesta o cambio de estado y, para quien atiende, las que esperan o en las
	 * que ha intervenido. Cuenta lo último que pasó: un mensaje, un cambio del equipo o la apertura (ADR-225).
	 */
	@Override
	public List<InboxThread> threads(UUID userId, int limit) {
		List<InboxThread> out = new ArrayList<>(jdbc.sql(LAST + """
				WHERE t.user_id = :u AND (m.created_at IS NOT NULL OR t.moved_at IS NOT NULL)
				ORDER BY GREATEST(m.created_at, t.moved_at) DESC LIMIT :limit
				""").param("u", userId).param("limit", limit).query((rs, n) -> thread(rs, userId, false)).list());
		if (staff.withPermission(SupportService.MANAGE).contains(userId)) {
			out.addAll(jdbc.sql(LAST + """
					WHERE t.user_id <> :u AND (t.awaiting_staff OR t.moved_by IN (t.user_id, :u)
					   OR EXISTS (SELECT 1 FROM support_messages x WHERE x.ticket_id = t.id AND x.author_id = :u))
					ORDER BY GREATEST(m.created_at, t.moved_at, t.created_at) DESC LIMIT :limit
					""").param("u", userId).param("limit", limit).query((rs, n) -> thread(rs, userId, true)).list());
		}
		return out;
	}

	private InboxThread thread(ResultSet rs, UUID me, boolean forStaff) throws SQLException {
		UUID id = rs.getObject("id", UUID.class);
		UUID owner = rs.getObject("user_id", UUID.class);
		Timestamp said = rs.getTimestamp("said_at");
		Timestamp moved = rs.getTimestamp("moved_at");
		String body = rs.getString("body");
		UUID author = owner;
		Timestamp at = rs.getTimestamp("created_at");
		if (moved != null && (said == null || moved.after(said))) {
			String note = rs.getString("note");
			body = I18n.resolve(SupportStatus.valueOf(rs.getString("status")).label) + (note == null ? "" : ": " + note);
			author = rs.getObject("moved_by", UUID.class);
			at = moved;
		}
		else if (said != null) {
			body = rs.getString("said");
			author = rs.getObject("author_id", UUID.class);
			at = said;
		}
		if (forStaff && !owner.equals(author) && !me.equals(author)) {
			// Ya la lleva alguien del equipo: no es algo por leer
			author = null;
		}
		String line = body.replaceAll("\\s+", " ").strip();
		return new InboxThread(source(), id, rs.getString("title"), forStaff ? owner : null,
				line.length() > 140 ? line.substring(0, 139) + "…" : line, author, at.toInstant(),
				(forStaff ? "/admin/support/" : "/support/") + id, "support_agent");
	}

	/** Solo en las conversaciones que abrió la propia persona. */
	@Override
	public List<InboxThread> search(UUID userId, String text, String like, int limit) {
		return jdbc.sql("""
				SELECT t.id, t.title, m.author_id, m.body, m.created_at
				FROM support_tickets t
				JOIN LATERAL (SELECT t.user_id AS author_id, t.body, t.created_at
				              UNION ALL SELECT author_id, body, created_at FROM support_messages WHERE ticket_id = t.id) m ON true
				WHERE t.user_id = :u AND hc_unaccent(lower(m.body)) LIKE hc_unaccent(:q)
				ORDER BY m.created_at DESC LIMIT :limit
				""")
			.param("u", userId)
			.param("q", like)
			.param("limit", limit)
			.query((rs, n) -> new InboxThread(source(), rs.getObject(1, UUID.class), rs.getString(2), null,
					InboxSource.around(rs.getString(4), text), rs.getObject(3, UUID.class), rs.getTimestamp(5).toInstant(),
					"/support/" + rs.getObject(1, UUID.class), "support_agent"))
			.list();
	}

	@Override
	public List<AdminMetric> metrics() {
		return jdbc.sql("""
				SELECT count(*), min(updated_at) FROM support_tickets
				WHERE awaiting_staff AND status NOT IN ('DONE', 'DECLINED')
				""")
			.query((rs, n) -> new AdminMetric("supportTickets", Group.ATTENTION, rs.getLong(1), "support_agent",
					"/admin/support", SupportService.MANAGE, 15,
					rs.getTimestamp(2) == null ? null : rs.getTimestamp(2).toInstant()))
			.list();
	}

	@Override
	public List<AdminUserFact> facts(UUID userId) {
		long count = jdbc.sql("SELECT count(*) FROM support_tickets WHERE user_id = :u")
			.param("u", userId)
			.query(Long.class)
			.single();
		return List.of(new AdminUserFact("supportTickets", count, "support_agent", null, 72));
	}

	@Override
	public Set<UUID> inUse(Collection<UUID> fileIds) {
		if (fileIds.isEmpty()) {
			return Set.of();
		}
		return new HashSet<>(jdbc.sql("""
				SELECT DISTINCT CAST(p AS uuid) FROM support_tickets, jsonb_array_elements_text(image_ids) p
				WHERE CAST(p AS uuid) IN (:ids)
				""").param("ids", fileIds).query(UUID.class).list());
	}

	@Override
	public String section() {
		return "support";
	}

	@Override
	public Object export(UUID userId) {
		return Map.of("requests", jdbc.sql("""
				SELECT id, kind, title, body, status, note, context::text AS context, created_at FROM support_tickets
				WHERE user_id = :u ORDER BY created_at
				""").param("u", userId).query().listOfRows(), "messages", jdbc.sql("""
				SELECT m.ticket_id, m.staff AS from_team, m.body, m.created_at FROM support_messages m
				JOIN support_tickets t ON t.id = m.ticket_id WHERE t.user_id = :u ORDER BY m.id
				""").param("u", userId).query().listOfRows(), "votes", jdbc.sql("""
				SELECT ticket_id, created_at FROM support_votes WHERE user_id = :u ORDER BY created_at
				""").param("u", userId).query().listOfRows());
	}

	/** Las ideas ya publicadas se quedan sin autor (hay gente que las votó); lo privado se borra. */
	@ApplicationModuleListener
	void on(UserAnonymized e) {
		UUID u = e.userId();
		jdbc.sql("DELETE FROM support_votes WHERE user_id = :u").param("u", u).update();
		jdbc.sql("DELETE FROM support_tickets WHERE user_id = :u AND (kind IN ('BUG', 'HELP') OR status = 'NEW')")
			.param("u", u)
			.update();
		jdbc.sql("DELETE FROM support_messages WHERE ticket_id IN (SELECT id FROM support_tickets WHERE user_id = :u)")
			.param("u", u)
			.update();
		jdbc.sql("UPDATE support_tickets SET user_id = NULL, context = NULL, image_ids = '[]'::jsonb WHERE user_id = :u")
			.param("u", u)
			.update();
	}

}
