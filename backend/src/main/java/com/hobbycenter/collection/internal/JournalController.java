package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.time.LocalDate;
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

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.collection.internal.JournalService.EntryData;
import com.hobbycenter.collection.internal.JournalService.EntryWithItem;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Diario de actividad (ADR-102): partidas, lecturas, visionados y sesiones. */
@RestController
@RequestMapping("/api/v1")
class JournalController {

	private final JournalService journal;

	JournalController(JournalService journal) {
		this.journal = journal;
	}

	record JournalPlayer(@Schema(requiredMode = REQUIRED) String name, @Schema(requiredMode = REQUIRED) boolean winner) {
	}

	/**
	 * @param kind PLAY (partida), READ (lectura), WATCH (visionado) o SESSION (sesión)
	 * @param day por defecto, hoy
	 * @param visibility PRIVATE (por defecto) o PUBLIC (sale en la actividad)
	 */
	record JournalEntryRequest(UUID itemId, @Schema(requiredMode = REQUIRED) JournalService.Kind kind, LocalDate day,
			Integer durationMinutes, List<JournalPlayer> players, String notes, UserItem.Visibility visibility) {
	}

	record JournalEntryView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) CollectionItemRef item,
			@Schema(requiredMode = REQUIRED) String kind, @Schema(requiredMode = REQUIRED) LocalDate day,
			Integer durationMinutes, @Schema(requiredMode = REQUIRED) List<JournalPlayer> players, String notes,
			@Schema(requiredMode = REQUIRED) String visibility, @Schema(requiredMode = REQUIRED) Instant createdAt) {
	}

	/** @param sessions entradas que cumplen el filtro; {@code minutes}: suma de sus duraciones */
	record JournalView(@Schema(requiredMode = REQUIRED) List<JournalEntryView> entries,
			@Schema(requiredMode = REQUIRED) int sessions, @Schema(requiredMode = REQUIRED) long minutes) {
	}

	/** Mi diario (como mucho 500 entradas), de un hobby, de un item o de un año. */
	@GetMapping("/me/journal")
	JournalView listMyJournal(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String section, @RequestParam(required = false) UUID itemId,
			@RequestParam(required = false) Integer year) {
		List<JournalEntryView> entries = journal.list(CurrentUser.id(), hobby, section, itemId, year)
			.stream()
			.map(JournalController::view)
			.toList();
		long minutes = entries.stream().mapToLong(e -> e.durationMinutes() == null ? 0 : e.durationMinutes()).sum();
		return new JournalView(entries, entries.size(), minutes);
	}

	@PostMapping("/me/journal")
	@ResponseStatus(HttpStatus.CREATED)
	JournalEntryView createJournalEntry(@RequestBody JournalEntryRequest r) {
		return view(journal.create(CurrentUser.id(), data(r)));
	}

	@PutMapping("/me/journal/{id}")
	JournalEntryView updateJournalEntry(@PathVariable UUID id, @RequestBody JournalEntryRequest r) {
		return view(journal.update(CurrentUser.id(), id, data(r)));
	}

	@DeleteMapping("/me/journal/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteJournalEntry(@PathVariable UUID id) {
		journal.delete(CurrentUser.id(), id);
	}

	private static EntryData data(JournalEntryRequest r) {
		return new EntryData(r.itemId(), r.kind(), r.day(), r.durationMinutes(),
				r.players() == null ? null
						: r.players().stream().map(p -> new JournalService.Player(p.name(), p.winner())).toList(),
				r.notes(), r.visibility());
	}

	private static JournalEntryView view(EntryWithItem e) {
		JournalService.Entry x = e.entry();
		return new JournalEntryView(x.id(), e.item(), x.kind().name(), x.day(), x.durationMinutes(),
				x.players().stream().map(p -> new JournalPlayer(p.name(), p.winner())).toList(), x.notes(),
				x.visibility().name(), x.createdAt());
	}

}
