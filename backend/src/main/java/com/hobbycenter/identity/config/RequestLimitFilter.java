package com.hobbycenter.identity.config;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Tope de peticiones por minuto de una persona (o de una IP sin sesión), para que un guion no deje sin
 * servicio a los demás (ADR-207). Se cuenta en memoria: es una protección de cada instancia y no puede
 * costar una consulta por petición. Las imágenes no cuentan: una pantalla pide muchas; tampoco las
 * de la cámara en directo, que son varias por segundo y no tocan la base de datos (ADR-359).
 */
public class RequestLimitFilter extends OncePerRequestFilter {

	private final int perMinute;

	private final ConcurrentHashMap<String, AtomicInteger> counts = new ConcurrentHashMap<>();

	private volatile long minute;

	/** @param perMinute 0 o menos: sin tope */
	public RequestLimitFilter(int perMinute) {
		this.perMinute = perMinute;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		String path = RequestPath.of(request);
		return perMinute <= 0 || !path.startsWith("/api/") || path.startsWith("/api/v1/files/")
				|| path.equals("/api/v1/me/scan-camera/stream") || path.equals("/api/v1/me/scan-camera/stream/film");
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (allowed(key(request), System.currentTimeMillis() / 60_000)) {
			chain.doFilter(request, response);
			return;
		}
		response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setHeader("Retry-After", "60");
		response.getWriter()
			.write("{\"type\":\"https://hobbycenter.app/problems/rate-limited\",\"title\":\"Too Many Requests\","
					+ "\"status\":429,\"detail\":\"Too many requests, try again in a minute\"}");
	}

	boolean allowed(String key, long now) {
		if (now != minute) {
			minute = now;
			counts.clear();
		}
		return counts.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet() <= perMinute;
	}

	private static String key(HttpServletRequest request) {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		return auth instanceof JwtAuthenticationToken jwt ? jwt.getName() : request.getRemoteAddr();
	}

}
