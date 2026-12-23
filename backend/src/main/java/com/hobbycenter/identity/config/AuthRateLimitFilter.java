package com.hobbycenter.identity.config;

import java.io.IOException;
import java.time.Duration;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.cluster.RateLimiter;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Rate limiting por IP en los endpoints públicos de autenticación: 10 peticiones por
 * minuto por IP y endpoint, contadas en la base de datos para que el límite sea el mismo
 * con varias instancias ({@link RateLimiter}, ADR-054).
 */
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

	static final String[] LIMITED_PATHS = { "/api/v1/auth/login", "/api/v1/auth/register",
			"/api/v1/auth/password/forgot", "/api/v1/auth/password/reset", "/api/v1/auth/verify-email/resend",
			"/api/v1/auth/oauth/app-exchange", "/api/v1/auth/login/mfa",
			"/api/v1/auth/login/mfa/trusted", "/api/v1/auth/verify-email" };

	private final RateLimiter limiter;

	private final int capacity;

	public AuthRateLimitFilter(RateLimiter limiter,
			@org.springframework.beans.factory.annotation.Value("${hobbycenter.identity.auth-rate-limit-per-minute:10}") int capacity) {
		this.limiter = limiter;
		this.capacity = capacity;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		if (!"POST".equals(request.getMethod())) {
			return true;
		}
		String path = RequestPath.of(request);
		for (String limited : LIMITED_PATHS) {
			if (limited.equals(path)) {
				return false;
			}
		}
		return true;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String key = "auth|" + request.getRemoteAddr() + "|" + RequestPath.of(request);
		if (limiter.tryAcquire(key, capacity, Duration.ofMinutes(1))) {
			chain.doFilter(request, response);
			return;
		}
		response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setHeader("Retry-After", "60");
		response.getWriter()
			.write("{\"type\":\"https://hobbycenter.app/problems/rate-limited\",\"title\":\"Too Many Requests\","
					+ "\"status\":429,\"detail\":\"Too many attempts, try again in a minute\"}");
	}

}
