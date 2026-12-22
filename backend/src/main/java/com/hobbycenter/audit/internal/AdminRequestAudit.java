package com.hobbycenter.audit.internal;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ClientInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Todo cambio hecho desde la administración queda en la auditoría, con quién y desde dónde (ADR-202),
 * también el que no tiene un evento propio. No guarda lo que se envió: puede llevar claves.
 */
@Configuration
class AdminRequestAudit implements HandlerInterceptor, WebMvcConfigurer {

	private static final Logger log = LoggerFactory.getLogger(AdminRequestAudit.class);

	private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");

	private final AuditLogWriter writer;

	AdminRequestAudit(AuditLogWriter writer) {
		this.writer = writer;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(this).addPathPatterns("/api/v1/admin/**");
	}

	@Override
	public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
		if (READS.contains(request.getMethod()) || response.getStatus() >= 400 || ex != null
				|| !(handler instanceof HandlerMethod method)) {
			return;
		}
		try {
			ClientInfo client = ClientInfo.from(request);
			writer.write(CurrentUser.idIfPresent().orElse(null), "admin.request", null, target(request), client.ip(),
					client.userAgent(), Map.of("operation", method.getMethod().getName(), "path", request.getRequestURI()));
		}
		catch (RuntimeException failure) {
			// El cambio ya está hecho: que no se pueda apuntar no lo deshace, pero tiene que verse
			log.error("Admin request not audited: {} {}", request.getMethod(), request.getRequestURI(), failure);
		}
	}

	private static UUID target(HttpServletRequest request) {
		if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> vars) {
			for (Object value : vars.values()) {
				try {
					return UUID.fromString(String.valueOf(value));
				}
				catch (IllegalArgumentException notAnId) {
					// Un slug o un código: ya está en la ruta
				}
			}
		}
		return null;
	}

}
