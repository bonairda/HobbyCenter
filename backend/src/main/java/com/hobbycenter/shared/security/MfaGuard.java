package com.hobbycenter.shared.security;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.web.ApiException;

/**
 * Verificación en dos pasos obligatoria para el equipo (panel de administración) y los equipos de
 * tienda (ADR-093): la sesión tiene que haberse abierto con el segundo paso (claim {@code mfa} del
 * access token). {@code hobbycenter.security.mfa-required=false} lo desactiva (desarrollo, tests y
 * E2E); en producción va siempre activo.
 */
@Component
public class MfaGuard {

	/** Claim del access token: la sesión pasó el segundo paso. */
	public static final String CLAIM = "mfa";

	/** Claim con la sesión (familia de refresh tokens) del access token. */
	public static final String SESSION_CLAIM = "sid";

	/** Claim: la persona tiene la verificación en dos pasos activada. */
	public static final String ENROLLED_CLAIM = "mfa_on";

	public static final String PROBLEM = "mfa-required";

	private final boolean required;

	public MfaGuard(@Value("${hobbycenter.security.mfa-required:true}") boolean required) {
		this.required = required;
	}

	public boolean required() {
		return required;
	}

	/** Falla con 403 {@code mfa-required} si la petición en curso no pasó el segundo paso. */
	public void require() {
		if (!required) {
			return;
		}
		if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt)) {
			return; // Sin sesión de usuario (tareas programadas): no aplica
		}
		if (Boolean.TRUE.equals(jwt.getToken().getClaimAsBoolean(CLAIM))) {
			return;
		}
		boolean enrolled = Boolean.TRUE.equals(jwt.getToken().getClaimAsBoolean(ENROLLED_CLAIM));
		throw new ApiException(HttpStatus.FORBIDDEN, PROBLEM,
				enrolled ? "Sign in again with your verification code" : "Turn on two-step verification to continue",
				Map.of("enrolled", enrolled));
	}

}
