package com.hobbycenter.support.internal;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.PageResponse;
import com.hobbycenter.support.internal.SupportDtos.AdminSupportTicketRow;
import com.hobbycenter.support.internal.SupportDtos.AdminSupportTicketView;
import com.hobbycenter.support.internal.SupportDtos.CreateSupportTicketRequest;
import com.hobbycenter.support.internal.SupportDtos.SupportKind;
import com.hobbycenter.support.internal.SupportDtos.SupportReplyRequest;
import com.hobbycenter.support.internal.SupportDtos.SupportStatus;
import com.hobbycenter.support.internal.SupportDtos.SupportTicketCreatedView;
import com.hobbycenter.support.internal.SupportDtos.SupportTicketRow;
import com.hobbycenter.support.internal.SupportDtos.SupportTicketView;
import com.hobbycenter.support.internal.SupportDtos.UpdateSupportTicketRequest;

import jakarta.validation.Valid;

/** Ideas, errores y ayuda (ADR-122). */
@RestController
@RequestMapping("/api/v1")
class SupportController {

	enum SupportIdeaSort {

		VOTES, NEWEST

	}

	private final SupportService service;

	SupportController(SupportService service) {
		this.service = service;
	}

	@PostMapping("/support/tickets")
	@ResponseStatus(HttpStatus.CREATED)
	SupportTicketCreatedView createSupportTicket(@Valid @RequestBody CreateSupportTicketRequest r) {
		return new SupportTicketCreatedView(service.create(CurrentUser.id(), r));
	}

	@GetMapping("/me/support/tickets")
	PageResponse<SupportTicketRow> listMySupportTickets(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return service.mine(CurrentUser.id(), page, size);
	}

	@GetMapping("/support/ideas")
	PageResponse<SupportTicketRow> listSupportIdeas(@RequestParam(required = false) String q,
			@RequestParam(required = false) SupportStatus status,
			@RequestParam(defaultValue = "VOTES") SupportIdeaSort sort, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		return service.ideas(CurrentUser.id(), q, status, sort == SupportIdeaSort.NEWEST, page, size);
	}

	@GetMapping("/support/tickets/{id}")
	SupportTicketView getSupportTicket(@PathVariable UUID id) {
		return service.view(id, CurrentUser.id());
	}

	@PutMapping("/support/tickets/{id}/vote")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void voteSupportIdea(@PathVariable UUID id) {
		service.vote(id, CurrentUser.id(), true);
	}

	@DeleteMapping("/support/tickets/{id}/vote")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unvoteSupportIdea(@PathVariable UUID id) {
		service.vote(id, CurrentUser.id(), false);
	}

	@PostMapping("/support/tickets/{id}/messages")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void replySupportTicket(@PathVariable UUID id, @Valid @RequestBody SupportReplyRequest r) {
		service.reply(id, CurrentUser.id(), r.body());
	}

	/** Su autor dice que ya está solucionado. */
	@PostMapping("/support/tickets/{id}/solve")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void solveSupportTicket(@PathVariable UUID id) {
		service.solve(id, CurrentUser.id());
	}

	// --- Equipo ---------------------------------------------------------------------------------

	/** @param closed las resueltas y descartadas en lugar de las abiertas */
	@GetMapping("/admin/support/tickets")
	@PreAuthorize("hasAuthority('support.manage')")
	PageResponse<AdminSupportTicketRow> listSupportTickets(@RequestParam(required = false) SupportKind kind,
			@RequestParam(defaultValue = "false") boolean closed, @RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return service.list(CurrentUser.id(), kind, closed, q, page, size);
	}

	@GetMapping("/admin/support/tickets/{id}")
	@PreAuthorize("hasAuthority('support.manage')")
	AdminSupportTicketView getAdminSupportTicket(@PathVariable UUID id) {
		return service.adminView(id, CurrentUser.id());
	}

	@PatchMapping("/admin/support/tickets/{id}")
	@PreAuthorize("hasAuthority('support.manage')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void updateSupportTicket(@PathVariable UUID id, @Valid @RequestBody UpdateSupportTicketRequest r) {
		service.update(id, CurrentUser.id(), r);
	}

	@PostMapping("/admin/support/tickets/{id}/messages")
	@PreAuthorize("hasAuthority('support.manage')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void answerSupportTicket(@PathVariable UUID id, @Valid @RequestBody SupportReplyRequest r) {
		service.answer(id, CurrentUser.id(), r.body());
	}

}
