package com.hobbycenter.identity.events;

import java.util.Set;
import java.util.UUID;

/**
 * Eventos de dominio de Identity. Incluyen IP y user agent para la auditoría.
 * Nunca contienen secretos (contraseñas, tokens).
 */
public final class IdentityEvents {

	private IdentityEvents() {
	}

	public record UserRegistered(UUID userId, String username, String language, String ip, String userAgent) {
	}

	public record UserEmailVerified(UUID userId) {
	}

	public record UserLoggedIn(UUID userId, String ip, String userAgent) {
	}

	public record LoginFailed(String identifier, String reason, String ip, String userAgent) {
	}

	public record PasswordChanged(UUID userId, boolean viaReset, String ip, String userAgent) {
	}

	public record RefreshTokenReused(UUID userId, UUID familyId, String ip, String userAgent) {
	}

	/** @param reported viene de un reporte: Moderación ya avisa a la persona ({@code UserWarned}) */
	public record UserStatusChanged(UUID userId, String oldStatus, String newStatus, UUID changedBy,
			boolean reported) {
	}

	/** Administración ve la cuenta como esa persona, en solo lectura (ADR-089). */
	public record UserImpersonated(UUID userId, UUID actorId, String reason, java.time.Instant until) {
	}

	public record ImpersonationEnded(UUID userId, UUID actorId) {
	}

	/** Cambio en un rol personalizado: created, updated o deleted (ADR-089). */
	public record RoleChanged(String code, String change, UUID actorId) {
	}

	/** Verificación en dos pasos activada (ADR-093). */
	public record MfaEnabled(UUID userId) {
	}

	/** Verificación en dos pasos quitada; {@code actorId} distinto de la persona si fue administración. */
	public record MfaDisabled(UUID userId, UUID actorId) {
	}

	public record MfaRecoveryCodeUsed(UUID userId) {
	}

	/** Inicio de sesión desde un dispositivo que la persona no había usado. */
	public record NewDeviceSignIn(UUID userId, String ip, String userAgent) {
	}

	/** Administración cerró sesiones de una persona ({@code familyId} null = todas). */
	public record UserSessionsRevoked(UUID userId, UUID actorId, UUID familyId, int count) {
	}

	/** @param names nombre en cada idioma de los roles que cambian, por su código */
	public record UserRolesChanged(UUID userId, Set<String> oldRoles, Set<String> newRoles, UUID changedBy,
			java.util.Map<String, java.util.Map<String, String>> names) {
	}

	public record UserDeletionRequested(UUID userId, String ip, String userAgent) {
	}

	public record UserDataExported(UUID userId, String ip, String userAgent) {
	}

	// --- Grafo social (Fase 8) -------------------------------------------------------

	public record UserFollowed(UUID followerId, UUID followeeId) {
	}

	public record FriendRequestSent(UUID requestId, UUID requesterId, UUID addresseeId) {
	}

	public record FriendRequestAccepted(UUID requestId, UUID requesterId, UUID addresseeId) {
	}

	public record UserBlocked(UUID blockerId, UUID blockedId) {
	}

	/** La cuenta borrada se anonimizó: cada módulo borra los datos personales que guarde. */
	public record UserAnonymized(UUID userId) {
	}

}
