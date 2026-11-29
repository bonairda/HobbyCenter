package com.hobbycenter.shared.security;

import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

import com.hobbycenter.shared.web.ApiException;

/**
 * Acceso al usuario autenticado (sujeto del JWT) desde cualquier módulo.
 */
public final class CurrentUser {

	private CurrentUser() {
	}

	public static Optional<UUID> idIfPresent() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
			return Optional.of(UUID.fromString(jwt.getSubject()));
		}
		return Optional.empty();
	}

	/** Nombre de usuario del token (claim {@code username}), si hay sesión. */
	public static Optional<String> username() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
			return Optional.ofNullable(jwt.getClaimAsString("username"));
		}
		return Optional.empty();
	}

	/** Sesión (familia de refresh tokens) del token en curso, claim {@code sid} (ADR-093). */
	public static Optional<UUID> sessionId() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.getPrincipal() instanceof Jwt jwt && jwt.getClaimAsString(MfaGuard.SESSION_CLAIM) != null) {
			try {
				return Optional.of(UUID.fromString(jwt.getClaimAsString(MfaGuard.SESSION_CLAIM)));
			}
			catch (IllegalArgumentException ex) {
				return Optional.empty();
			}
		}
		return Optional.empty();
	}

	/** La sesión en curso pasó el segundo paso (claim {@code mfa}). */
	public static boolean mfaPassed() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		return auth != null && auth.getPrincipal() instanceof Jwt jwt
				&& Boolean.TRUE.equals(jwt.getClaimAsBoolean(MfaGuard.CLAIM));
	}

	public static UUID id() {
		return idIfPresent()
			.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Authentication required"));
	}

	public static boolean hasAuthority(String authority) {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		return auth != null && auth.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
	}

}
