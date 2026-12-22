package com.hobbycenter.system.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Deja en el registro las peticiones que tardan demasiado (ADR-202), sin sus parámetros: llevan datos de personas. */
@Configuration
class SlowRequests implements HandlerInterceptor, WebMvcConfigurer {

	private static final Logger log = LoggerFactory.getLogger(SlowRequests.class);

	private static final String START = SlowRequests.class.getName();

	private final long limitMs;

	SlowRequests(@Value("${hobbycenter.slow-request-ms:1000}") long limitMs) {
		this.limitMs = limitMs;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/**").order(Integer.MIN_VALUE);
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (request.getAttribute(START) == null) {
			request.setAttribute(START, System.nanoTime());
		}
		return true;
	}

	@Override
	public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
		// Los avisos en directo dejan la petición abierta a propósito
		if (request.isAsyncStarted() || request.getDispatcherType() == jakarta.servlet.DispatcherType.ASYNC
				|| !(request.getAttribute(START) instanceof Long start)) {
			return;
		}
		long ms = (System.nanoTime() - start) / 1_000_000;
		if (ms >= limitMs) {
			log.warn("Slow request: {} {} -> {} in {} ms", request.getMethod(),
					request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE), response.getStatus(), ms);
		}
	}

}
