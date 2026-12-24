package com.hobbycenter.identity.config;

import java.io.IOException;
import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * «Ver como usuario» (ADR-292): con la cabecera {@code X-View-As: user}, la petición va sin los permisos
 * del equipo, así que todo contesta como a una persona cualquiera. Solo quita permisos, nunca da.
 */
public class ViewAsUserFilter extends OncePerRequestFilter {

	static final String HEADER = "X-View-As";

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if ("user".equals(request.getHeader(HEADER)) && auth instanceof JwtAuthenticationToken jwt
				&& !jwt.getAuthorities().isEmpty()) {
			JwtAuthenticationToken plain = new JwtAuthenticationToken(jwt.getToken(), List.of(), jwt.getName());
			plain.setDetails(jwt.getDetails());
			SecurityContext context = SecurityContextHolder.createEmptyContext();
			context.setAuthentication(plain);
			SecurityContextHolder.setContext(context);
		}
		chain.doFilter(request, response);
	}

}
