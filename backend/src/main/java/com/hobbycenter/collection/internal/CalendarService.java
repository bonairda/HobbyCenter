package com.hobbycenter.collection.internal;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionEvents.CalendarNoteDue;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.shared.web.ApiException;

/**
 * Lo que cada persona se apunta en el calendario de un hobby (ADR-244): un torneo, una feria, el día que
 * llega un pedido. Solo lo ve ella. Con recordatorio, avisa una vez.
 */
@Service
@Transactional
class CalendarService {

	private static final int MAX_NOTES = 2000;

	private static final List<Integer> REMINDERS = List.of(0, 1, 7);

	private final JdbcClient jdbc;

	private final HobbyRules rules;

	private final ItemCatalog items;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	CalendarService(JdbcClient jdbc, HobbyRules rules, ItemCatalog items, ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.rules = rules;
		this.items = items;
		this.events = events;
		this.clock = clock;
	}

	/** @param remindBefore días antes (0, 1 o 7); null = sin aviso */
	record Note(UUID id, LocalDate day, LocalTime time, String title, String notes, Integer remindBefore) {
	}

	/** @param section sección del hobby en la que se apunta (ADR-124); las de otra no salen */
	record NoteData(LocalDate day, LocalTime time, String title, String notes, Integer remindBefore, String section) {
	}

	@Transactional(readOnly = true)
	List<Note> month(UUID userId, String hobbySlug, String section, YearMonth month) {
		return jdbc.sql("""
				SELECT * FROM calendar_notes
				WHERE user_id = :u AND hobby_id = :h AND day BETWEEN :from AND :to
				  AND (CAST(:section AS text) IS NULL OR section IS NULL OR section = :section)
				ORDER BY day, at_time NULLS FIRST, created_at
				""")
			.param("u", userId)
			.param("h", hobby(hobbySlug).id())
			.param("section", section == null || section.isBlank() ? null : section)
			.param("from", Date.valueOf(month.atDay(1)))
			.param("to", Date.valueOf(month.atEndOfMonth()))
			.query(CalendarService::map)
			.list();
	}

	Note create(UUID userId, String hobbySlug, NoteData data) {
		HobbySummary hobby = hobby(hobbySlug);
		NoteData d = valid(data);
		if (jdbc.sql("SELECT count(*) FROM calendar_notes WHERE user_id = :u").param("u", userId).query(Integer.class).single() >= MAX_NOTES) {
			throw ApiException.unprocessable("too-many-notes", "At most " + MAX_NOTES + " calendar notes");
		}
		UUID id = UUID.randomUUID();
		String section = items.sections(hobby.id()).stream().anyMatch(s -> s.code().equals(d.section())) ? d.section() : null;
		params(jdbc.sql("""
				INSERT INTO calendar_notes (id, user_id, hobby_id, section, day, at_time, title, notes, remind_before, created_at)
				VALUES (:id, :u, :h, :section, :day, :time, :title, :notes, :remind, :now)
				"""), d).param("id", id)
			.param("u", userId)
			.param("h", hobby.id())
			.param("section", section)
			.param("now", Timestamp.from(clock.instant()))
			.update();
		return own(userId, id);
	}

	/** Cambia el apunte; si ahora cae en otro día o con otro recordatorio, vuelve a avisar. */
	Note update(UUID userId, UUID id, NoteData data) {
		NoteData d = valid(data);
		own(userId, id);
		params(jdbc.sql("""
				UPDATE calendar_notes SET reminded_at = CASE WHEN day = :day AND remind_before IS NOT DISTINCT FROM CAST(:remind AS int)
				                                             THEN reminded_at END,
				       day = :day, at_time = :time, title = :title, notes = :notes, remind_before = :remind
				WHERE id = :id AND user_id = :u
				"""), d).param("id", id).param("u", userId).update();
		return own(userId, id);
	}

	void delete(UUID userId, UUID id) {
		if (jdbc.sql("DELETE FROM calendar_notes WHERE id = :id AND user_id = :u").param("id", id).param("u", userId).update() == 0) {
			throw ApiException.notFound("Calendar note");
		}
	}

	/** Los que toca recordar. Los de días pasados ya no: con el servidor apagado, el aviso llegaría tarde. */
	int send(LocalDate today) {
		record Due(UUID id, UUID userId, UUID hobbyId, String title, LocalDate day) {
		}
		List<Due> due = jdbc.sql("""
				UPDATE calendar_notes SET reminded_at = :now
				WHERE reminded_at IS NULL AND remind_before IS NOT NULL AND day >= :today AND day - remind_before <= :today
				RETURNING id, user_id, hobby_id, title, day
				""")
			.param("now", Timestamp.from(clock.instant()))
			.param("today", Date.valueOf(today))
			.query((rs, n) -> new Due(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
					rs.getString(4), rs.getObject(5, LocalDate.class)))
			.list();
		due.forEach(d -> rules.activeHobby(d.hobbyId())
			.ifPresent(h -> events.publishEvent(new CalendarNoteDue(d.userId(), d.id(), h.slug(), d.title(), d.day()))));
		return due.size();
	}

	private Note own(UUID userId, UUID id) {
		return jdbc.sql("SELECT * FROM calendar_notes WHERE id = :id AND user_id = :u")
			.param("id", id)
			.param("u", userId)
			.query(CalendarService::map)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Calendar note"));
	}

	private static JdbcClient.StatementSpec params(JdbcClient.StatementSpec q, NoteData d) {
		return q.param("day", Date.valueOf(d.day()))
			.param("time", d.time(), Types.TIME)
			.param("title", d.title())
			.param("notes", d.notes())
			.param("remind", d.remindBefore(), Types.INTEGER);
	}

	private static NoteData valid(NoteData d) {
		String title = d.title() == null ? "" : d.title().strip();
		if (title.isEmpty() || title.length() > 120) {
			throw ApiException.badRequest("validation", "title: 1-120 characters");
		}
		String notes = d.notes() == null || d.notes().isBlank() ? null : d.notes().strip();
		if (notes != null && notes.length() > 1000) {
			throw ApiException.badRequest("validation", "notes: maximum 1000 characters");
		}
		if (d.day() == null || d.day().getYear() < 1970 || d.day().getYear() > 2200) {
			throw ApiException.badRequest("validation", "day: required");
		}
		if (d.remindBefore() != null && !REMINDERS.contains(d.remindBefore())) {
			throw ApiException.badRequest("validation", "remindBefore: 0, 1 or 7");
		}
		return new NoteData(d.day(), d.time(), title, notes, d.remindBefore(), d.section());
	}

	private HobbySummary hobby(String slug) {
		return rules.activeHobby(slug).orElseThrow(() -> ApiException.notFound("Hobby"));
	}

	private static Note map(ResultSet rs, int n) throws SQLException {
		return new Note(rs.getObject("id", UUID.class), rs.getObject("day", LocalDate.class),
				rs.getObject("at_time", LocalTime.class), rs.getString("title"), rs.getString("notes"),
				rs.getObject("remind_before", Integer.class));
	}

}
