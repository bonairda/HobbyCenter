package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.CalendarService.Note;
import com.hobbycenter.collection.internal.CalendarService.NoteData;
import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;

/** Apuntes propios en el calendario de un hobby (ADR-244). */
@RestController
@RequestMapping("/api/v1/me/hobbies/{hobby}/calendar")
class CalendarController {

	private final CalendarService service;

	private final ReleaseReminderService reminders;

	CalendarController(CalendarService service, ReleaseReminderService reminders) {
		this.service = service;
		this.reminders = reminders;
	}

	/** @param time hora ({@code HH:mm}), si la tiene; {@code remindBefore}: 0, 1 o 7 días antes */
	record CalendarNoteRequest(@Schema(requiredMode = REQUIRED) LocalDate day, @Schema(type = "string") String time,
			@Schema(requiredMode = REQUIRED) String title, String notes, Integer remindBefore, String section) {
	}

	record CalendarNoteView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) LocalDate day,
			String time, @Schema(requiredMode = REQUIRED) String title, String notes, Integer remindBefore) {
	}

	@GetMapping
	List<CalendarNoteView> listCalendarNotes(@PathVariable String hobby, @RequestParam String month,
			@RequestParam(required = false) String section) {
		try {
			return service.month(CurrentUser.id(), hobby, section, YearMonth.parse(month))
				.stream()
				.map(CalendarController::view)
				.toList();
		}
		catch (DateTimeParseException ex) {
			throw ApiException.badRequest("validation", "month: yyyy-MM expected");
		}
	}

	/** Lo que tiene «Avísame cuando salga», de cualquier mes y por fecha (ADR-301). */
	@GetMapping("/reminders")
	List<CollectionItemRef> listAwaitedReleases(@PathVariable String hobby,
			@RequestParam(required = false) String section) {
		return reminders.pending(CurrentUser.id(), hobby, section);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	CalendarNoteView createCalendarNote(@PathVariable String hobby, @RequestBody CalendarNoteRequest r) {
		return view(service.create(CurrentUser.id(), hobby, data(r)));
	}

	@PutMapping("/{id}")
	CalendarNoteView updateCalendarNote(@PathVariable String hobby, @PathVariable UUID id,
			@RequestBody CalendarNoteRequest r) {
		return view(service.update(CurrentUser.id(), id, data(r)));
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteCalendarNote(@PathVariable String hobby, @PathVariable UUID id) {
		service.delete(CurrentUser.id(), id);
	}

	private static NoteData data(CalendarNoteRequest r) {
		try {
			return new NoteData(r.day(), r.time() == null || r.time().isBlank() ? null : LocalTime.parse(r.time()),
					r.title(), r.notes(), r.remindBefore(), r.section());
		}
		catch (DateTimeParseException ex) {
			throw ApiException.badRequest("validation", "time: HH:mm expected");
		}
	}

	private static CalendarNoteView view(Note n) {
		return new CalendarNoteView(n.id(), n.day(),
				n.time() == null ? null : n.time().format(DateTimeFormatter.ofPattern("HH:mm")), n.title(), n.notes(),
				n.remindBefore());
	}

}
