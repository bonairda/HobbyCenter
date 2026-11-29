package com.hobbycenter.identity.web;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.application.AccessTokenService;
import com.hobbycenter.identity.application.AdminPeopleService;
import com.hobbycenter.shared.admin.AdminUserFacts;
import com.hobbycenter.shared.admin.AdminUserFacts.AdminUserFact;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;

/** Ficha de una persona en el panel: cifras, sesiones, notas y «ver como» (ADR-089). */
@RestController
@RequestMapping("/api/v1")
class AdminPeopleController {

	private final AdminPeopleService people;

	private final List<AdminUserFacts> facts;

	private final UserDirectory directory;

	AdminPeopleController(AdminPeopleService people, List<AdminUserFacts> facts, UserDirectory directory) {
		this.people = people;
		this.facts = facts;
		this.directory = directory;
	}

	record UserSessionView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) Instant startedAt,
			@Schema(requiredMode = REQUIRED) Instant lastUsedAt, @Schema(requiredMode = REQUIRED) Instant expiresAt,
			String userAgent, String ip) {
	}

	record AdminNoteView(@Schema(requiredMode = REQUIRED) UUID id, String author,
			@Schema(requiredMode = REQUIRED) String body, @Schema(requiredMode = REQUIRED) Instant createdAt) {
	}

	record AdminNoteRequest(String body) {
	}

	record RevokedSessionsView(@Schema(requiredMode = REQUIRED) int revoked) {
	}

	record ImpersonationRequest(String reason) {
	}

	record ImpersonationView(@Schema(requiredMode = REQUIRED) String accessToken,
			@Schema(requiredMode = REQUIRED) long expiresInSeconds, @Schema(requiredMode = REQUIRED) String username) {
	}

	@GetMapping("/admin/users/{id}/facts")
	@PreAuthorize("hasAuthority('admin.user.read')")
	List<AdminUserFact> listUserFacts(@PathVariable UUID id) {
		return facts.stream()
			.flatMap(f -> f.facts(id).stream())
			.sorted(Comparator.comparingInt(AdminUserFact::order))
			.toList();
	}

	@GetMapping("/admin/users/{id}/sessions")
	@PreAuthorize("hasAuthority('admin.user.read')")
	List<UserSessionView> listUserSessions(@PathVariable UUID id) {
		return people.sessions(id)
			.stream()
			.map(s -> new UserSessionView(s.id(), s.startedAt(), s.lastUsedAt(), s.expiresAt(), s.userAgent(), s.ip()))
			.toList();
	}

	@DeleteMapping("/admin/users/{id}/sessions/{sessionId}")
	@PreAuthorize("hasAuthority('admin.user.write')")
	RevokedSessionsView revokeUserSession(@PathVariable UUID id, @PathVariable UUID sessionId) {
		return new RevokedSessionsView(people.revokeSessions(id, sessionId));
	}

	@DeleteMapping("/admin/users/{id}/sessions")
	@PreAuthorize("hasAuthority('admin.user.write')")
	RevokedSessionsView revokeAllUserSessions(@PathVariable UUID id) {
		return new RevokedSessionsView(people.revokeSessions(id, null));
	}

	@GetMapping("/admin/users/{id}/notes")
	@PreAuthorize("hasAuthority('admin.user.read')")
	List<AdminNoteView> listUserNotes(@PathVariable UUID id) {
		List<AdminPeopleService.Note> notes = people.notes(id);
		Map<UUID, UserDirectory.PublicUser> authors = directory
			.byIds(notes.stream().map(AdminPeopleService.Note::authorId).toList());
		return notes.stream()
			.map(n -> new AdminNoteView(n.id(),
					authors.containsKey(n.authorId()) ? authors.get(n.authorId()).username() : null, n.body(),
					n.createdAt()))
			.toList();
	}

	@PostMapping("/admin/users/{id}/notes")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAuthority('admin.user.write')")
	AdminNoteView addUserNote(@PathVariable UUID id, @RequestBody AdminNoteRequest r) {
		AdminPeopleService.Note n = people.addNote(id, r.body());
		return new AdminNoteView(n.id(), directory.byId(n.authorId()).map(UserDirectory.PublicUser::username).orElse(null),
				n.body(), n.createdAt());
	}

	@DeleteMapping("/admin/users/{id}/notes/{noteId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('admin.user.write')")
	void deleteUserNote(@PathVariable UUID id, @PathVariable UUID noteId) {
		people.deleteNote(id, noteId);
	}

	/** Ver HobbyCenter como esta persona, en solo lectura y durante 30 minutos. */
	@PostMapping("/admin/users/{id}/impersonation")
	@PreAuthorize("hasAuthority('admin.impersonate')")
	ImpersonationView impersonateUser(@PathVariable UUID id, @RequestBody ImpersonationRequest r) {
		AdminPeopleService.Impersonation i = people.impersonate(id, r.reason());
		return new ImpersonationView(i.accessToken(), i.expiresInSeconds(), i.username());
	}

	/** Termina «ver como» (con el token de la suplantación; queda en la auditoría). */
	@PostMapping("/impersonation/end")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void endImpersonation() {
		if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt
				&& jwt.getToken().getClaims().get(AccessTokenService.IMPERSONATED_BY) instanceof String actor) {
			people.endImpersonation(CurrentUser.id(), UUID.fromString(actor));
		}
	}

}
