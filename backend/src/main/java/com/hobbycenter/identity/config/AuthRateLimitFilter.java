package com.hobbycenter.identity.config;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Rate limiting por IP en los endpoints públicos de autenticación (Bucket4j en
 * memoria; pasará a Redis cuando haya varias instancias). 10 peticiones por
 * minuto por IP y endpoint.
 */
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

	static final String[] LIMITED_PATHS = { "/api/v1/auth/login", "/api/v1/auth/register",
			"/api/v1/auth/password/forgot", "/api/v1/auth/password/reset", "/api/v1/auth/verify-email/resend" };

	private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

	private final long capacity;

	public AuthRateLimitFilter(
			@org.springframework.beans.factory.annotation.Value("${hobbycenter.identity.auth-rate-limit-per-minute:10}") long capacity) {
		this.capacity = capacity;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		if (!"POST".equals(request.getMethod())) {
			return true;
		}
		String path = request.getRequestURI();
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
		String key = request.getRemoteAddr() + "|" + request.getRequestURI();
		Bucket bucket = buckets.computeIfAbsent(key, k -> Bucket.builder()
			.addLimit(Bandwidth.builder().capacity(capacity).refillGreedy(capacity, Duration.ofMinutes(1)).build())
			.build());
		if (bucket.tryConsume(1)) {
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

	/** Evita crecimiento indefinido del mapa: los buckets se recrean llenos. */
	@Scheduled(fixedDelay = 10, timeUnit = java.util.concurrent.TimeUnit.MINUTES)
	void evictBuckets() {
		buckets.clear();
	}

}
