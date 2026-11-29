package com.hobbycenter.identity.config;

import java.io.IOException;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import com.hobbycenter.shared.security.MfaGuard;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * El panel de administración exige una sesión abierta con el segundo paso (ADR-093): sin ella,
 * {@code /api/v1/admin/**} responde 403 {@code mfa-required} (con {@code enrolled}: si la persona
 * ya la tiene activada y solo debe volver a entrar).
 */
public class AdminMfaFilter extends OncePerRequestFilter {

	private final MfaGuard guard;

	public AdminMfaFilter(MfaGuard guard) {
		this.guard = guard;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !guard.required() || !request.getRequestURI().startsWith("/api/v1/admin/");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth instanceof JwtAuthenticationToken jwt
				&& !Boolean.TRUE.equals(jwt.getToken().getClaimAsBoolean(MfaGuard.CLAIM))) {
			boolean enrolled = Boolean.TRUE.equals(jwt.getToken().getClaimAsBoolean(MfaGuard.ENROLLED_CLAIM));
			response.setStatus(HttpStatus.FORBIDDEN.value());
			response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
			response.getWriter()
				.write("{\"type\":\"https://hobbycenter.app/problems/" + MfaGuard.PROBLEM + "\",\"title\":\"Forbidden\","
						+ "\"status\":403,\"detail\":\"Two-step verification is required\",\"enrolled\":" + enrolled
						+ "}");
			return;
		}
		chain.doFilter(request, response);
	}

}
