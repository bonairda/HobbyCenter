package com.hobbycenter.identity.config;

import org.springframework.web.util.UrlPathHelper;

import jakarta.servlet.http.HttpServletRequest;

/**
 * La dirección tal como la entiende el servidor al elegir el controlador: descodificada. Comparar la
 * que llega escrita dejaba esquivar un filtro con una letra codificada ({@code %61dmin}, ADR-207).
 */
final class RequestPath {

	private static final UrlPathHelper HELPER = new UrlPathHelper();

	private RequestPath() {
	}

	static String of(HttpServletRequest request) {
		return HELPER.getPathWithinApplication(request);
	}

}
