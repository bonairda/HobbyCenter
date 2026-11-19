package com.hobbycenter.shared.web;

import jakarta.servlet.http.HttpServletRequest;

/**
 * IP y user agent de la petición (para auditoría y sesiones). La IP real llega
 * vía {@code server.forward-headers-strategy} cuando hay proxy delante.
 */
public record ClientInfo(String ip, String userAgent) {

	private static final int MAX_USER_AGENT = 255;

	public static ClientInfo from(HttpServletRequest request) {
		String ua = request.getHeader("User-Agent");
		if (ua != null && ua.length() > MAX_USER_AGENT) {
			ua = ua.substring(0, MAX_USER_AGENT);
		}
		return new ClientInfo(request.getRemoteAddr(), ua);
	}

	public static ClientInfo unknown() {
		return new ClientInfo(null, null);
	}

}
