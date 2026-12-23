package com.hobbycenter.identity.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.domain.UserStatus;
import com.hobbycenter.identity.events.IdentityEvents.ImpersonationEnded;
import com.hobbycenter.identity.events.IdentityEvents.UserImpersonated;
import com.hobbycenter.identity.events.IdentityEvents.UserSessionsRevoked;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/** Ficha de una persona en el panel: sesiones, notas y «ver como» (ADR-089). */
@Service
public class AdminPeopleService {

	/** Una sesión = una familia de refresh tokens (un inicio de sesión en un dispositivo). */
	public record Session(UUID id, Instant startedAt, Instant lastUsedAt, Instant expiresAt, String userAgent,
			String ip) {
	}

	public record Note(UUID id, UUID authorId, String body, Instant createdAt) {
	}

	public record Impersonation(String accessToken, long expiresInSeconds, String username) {
	}

	private final JdbcClient jdbc;

	private final AdminUserService users;

	private final AccessTokenService tokens;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final TrustedDevices trusted;

	AdminPeopleService(TrustedDevices trusted, JdbcClient jdbc, AdminUserService users, AccessTokenService tokens,
			ApplicationEventPublisher events, Clock clock) {
		this.trusted = trusted;
		this.jdbc = jdbc;
		this.users = users;
		this.tokens = tokens;
		this.events = events;
		this.clock = clock;
	}

	// --- Sesiones ---------------------------------------------------------------------------

	@Transactional(readOnly = true)
	public List<Session> sessions(UUID userId) {
		users.get(userId);
		return jdbc.sql("""
				SELECT family_id, min(created_at) AS started, max(created_at) AS last_used, max(expires_at) AS expires,
				       (array_agg(user_agent ORDER BY created_at DESC))[1] AS ua,
				       host((array_agg(ip ORDER BY created_at DESC))[1]) AS ip
				FROM refresh_tokens
				WHERE user_id = :u
				GROUP BY family_id
				HAVING bool_or(revoked_at IS NULL AND expires_at > now())
				ORDER BY max(created_at) DESC
				""")
			.param("u", userId)
			.query((rs, n) -> new Session(rs.getObject("family_id", UUID.class), rs.getTimestamp("started").toInstant(),
					rs.getTimestamp("last_used").toInstant(), rs.getTimestamp("expires").toInstant(), rs.getString("ua"),
					rs.getString("ip")))
			.list();
	}

	/** Cierra una sesión ({@code familyId}) o todas (null). Devuelve cuántos tokens se revocaron. */
	@Transactional
	public int revokeSessions(UUID userId, UUID familyId) {
		users.get(userId);
		String sql = "UPDATE refresh_tokens SET revoked_at = :now WHERE user_id = :u AND revoked_at IS NULL"
				+ (familyId == null ? "" : " AND family_id = :f");
		var stmt = jdbc.sql(sql).param("now", Timestamp.from(clock.instant())).param("u", userId);
		if (familyId != null) {
			stmt = stmt.param("f", familyId);
		}
		int count = stmt.update();
		if (familyId == null) {
			trusted.forgetAll(userId);
		}
		else {
			trusted.forgetSession(userId, familyId);
		}
		if (count > 0) {
			events.publishEvent(new UserSessionsRevoked(userId, CurrentUser.id(), familyId, count));
		}
		return count;
	}

	// --- Notas internas ------------------------------------------------------------------------

	@Transactional(readOnly = true)
	public List<Note> notes(UUID userId) {
		return jdbc.sql("SELECT id, author_id, body, created_at FROM admin_user_notes WHERE user_id = :u ORDER BY created_at DESC")
			.param("u", userId)
			.query((rs, n) -> new Note(rs.getObject("id", UUID.class), rs.getObject("author_id", UUID.class),
					rs.getString("body"), rs.getTimestamp("created_at").toInstant()))
			.list();
	}

	@Transactional
	public Note addNote(UUID userId, String body) {
		users.get(userId);
		String text = body == null ? "" : body.strip();
		if (text.isEmpty() || text.length() > 2000) {
			throw ApiException.badRequest("validation", "body: 1-2000 characters");
		}
		Note note = new Note(Ids.newId(), CurrentUser.id(), text, clock.instant());
		jdbc.sql("INSERT INTO admin_user_notes (id, user_id, author_id, body, created_at) VALUES (:id, :u, :a, :b, :at)")
			.param("id", note.id())
			.param("u", userId)
			.param("a", note.authorId())
			.param("b", text)
			.param("at", Timestamp.from(note.createdAt()))
			.update();
		return note;
	}

	/** Borra una nota: su autor o quien gestiona roles. */
	@Transactional
	public void deleteNote(UUID userId, UUID noteId) {
		UUID author = jdbc.sql("SELECT author_id FROM admin_user_notes WHERE id = :id AND user_id = :u")
			.param("id", noteId)
			.param("u", userId)
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Note"));
		if (!author.equals(CurrentUser.id()) && !CurrentUser.hasAuthority(AdminUserService.ROLE_MANAGE)) {
			throw ApiException.forbidden("forbidden", "Only the author can delete this note");
		}
		jdbc.sql("DELETE FROM admin_user_notes WHERE id = :id").param("id", noteId).update();
	}

	// --- Ver como esta persona -----------------------------------------------------------------

	/**
	 * Token de solo lectura para ver HobbyCenter como la persona. Nunca sobre una misma ni sobre
	 * cuentas con acceso al panel; solo cuentas activas; el motivo es obligatorio.
	 */
	@Transactional
	public Impersonation impersonate(UUID userId, String reason) {
		UUID actor = CurrentUser.id();
		String why = reason == null ? "" : reason.strip();
		if (why.length() < 5 || why.length() > 500) {
			throw ApiException.badRequest("validation", "reason: 5-500 characters");
		}
		if (actor.equals(userId)) {
			throw ApiException.unprocessable("cannot-modify-self", "You cannot view as yourself");
		}
		User user = users.get(userId);
		if (user.getStatus() != UserStatus.ACTIVE) {
			throw ApiException.unprocessable("invalid-status", "Only active accounts");
		}
		if (user.permissionCodes().contains("admin.access")) {
			throw ApiException.forbidden("impersonation-staff", "Staff accounts cannot be viewed as");
		}
		AccessTokenService.AccessToken token = tokens.issueImpersonation(user, actor);
		events.publishEvent(new UserImpersonated(userId, actor, why,
				clock.instant().plus(AccessTokenService.IMPERSONATION_TTL)));
		return new Impersonation(token.value(), token.expiresInSeconds(), user.getUsername());
	}

	/** Transaccional: los listeners de los módulos (auditoría) se disparan tras el commit. */
	@Transactional
	public void endImpersonation(UUID userId, UUID actorId) {
		events.publishEvent(new ImpersonationEnded(userId, actorId));
	}

}
