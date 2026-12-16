package com.hobbycenter.support.internal;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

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

	private final JdbcClient jdbc;

	SupportContributions(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public String source() {
		return "SUPPORT";
	}

	@Override
	public List<InboxThread> threads(UUID userId, int limit) {
		return jdbc.sql("""
				SELECT t.id, t.title, m.author_id, m.body, m.created_at FROM support_tickets t
				JOIN LATERAL (SELECT author_id, body, created_at FROM support_messages WHERE ticket_id = t.id
				              ORDER BY id DESC LIMIT 1) m ON true
				WHERE t.user_id = :u ORDER BY m.created_at DESC LIMIT :limit
				""").param("u", userId).param("limit", limit).query((rs, n) -> {
			UUID id = rs.getObject("id", UUID.class);
			String body = rs.getString("body").replaceAll("\\s+", " ").strip();
			return new InboxThread(source(), id, rs.getString("title"), null,
					body.length() > 140 ? body.substring(0, 139) + "…" : body, rs.getObject("author_id", UUID.class),
					rs.getTimestamp("created_at").toInstant(), "/support/" + id, "support_agent");
		}).list();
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
