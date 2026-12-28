package com.hobbycenter.identity.config;

import java.io.IOException;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import com.hobbycenter.identity.application.AccessTokenService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * «Ver como esta persona» es solo de lectura (ADR-089): con un token de suplantación, todo lo que
 * no sea GET/HEAD/OPTIONS se rechaza con 403 {@code impersonation-read-only}, salvo terminarla.
 */
public class ImpersonationReadOnlyFilter extends OncePerRequestFilter {

	private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS");

	static final String END_PATH = "/api/v1/impersonation/end";

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		boolean impersonating = auth instanceof JwtAuthenticationToken jwt
				&& jwt.getToken().getClaims().containsKey(AccessTokenService.IMPERSONATED_BY);
		// La cámara de su móvil no se mira ni siquiera viendo como esa persona (ADR-359)
		if (impersonating && (RequestPath.of(request).startsWith("/api/v1/me/scan-camera")
				|| !SAFE.contains(request.getMethod()) && !END_PATH.equals(RequestPath.of(request)))) {
			response.setStatus(HttpStatus.FORBIDDEN.value());
			response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
			response.getWriter()
				.write("{\"type\":\"https://hobbycenter.app/problems/impersonation-read-only\",\"title\":\"Forbidden\","
						+ "\"status\":403,\"detail\":\"Viewing as another person is read-only\"}");
			return;
		}
		chain.doFilter(request, response);
	}

}
