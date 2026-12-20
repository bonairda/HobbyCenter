package com.hobbycenter.shared.web;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

/**
 * IP, user agent y dispositivo de la petición (para auditoría y sesiones). La IP real llega
 * vía {@code server.forward-headers-strategy} cuando hay proxy delante.
 */
public record ClientInfo(String ip, String userAgent, String deviceId) {

	/** Cookie con el id del dispositivo (navegador o app), para avisar de inicios de sesión nuevos. */
	public static final String DEVICE_COOKIE = "hc_device";

	private static final int MAX_USER_AGENT = 255;

	private static final Pattern IPV4 = Pattern
		.compile("((25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1?\\d?\\d)");

	private static final Pattern IPV6 = Pattern.compile("[0-9a-fA-F:.]*:[0-9a-fA-F:.]*");

	public static ClientInfo from(HttpServletRequest request) {
		String ua = request.getHeader("User-Agent");
		if (ua != null && ua.length() > MAX_USER_AGENT) {
			ua = ua.substring(0, MAX_USER_AGENT);
		}
		String device = null;
		if (request.getCookies() != null) {
			for (jakarta.servlet.http.Cookie c : request.getCookies()) {
				if (DEVICE_COOKIE.equals(c.getName()) && c.getValue() != null && c.getValue().matches("[0-9a-f-]{36}")) {
					device = c.getValue();
				}
			}
		}
		return new ClientInfo(cleanIp(request.getRemoteAddr()), ua, device);
	}

	/**
	 * Una IP como la guarda PostgreSQL ({@code inet}): detrás de un proxy, una IPv6 llega entre
	 * corchetes. Lo que no es una IP se queda en null, para no perder por ello el registro.
	 */
	public static String cleanIp(String raw) {
		if (raw == null) {
			return null;
		}
		String ip = raw.strip().replaceFirst("^\\[([^\\]]*)\\](:\\d+)?$", "$1").replaceFirst("%.*$", "");
		if (IPV4.matcher(ip).matches()) {
			return ip;
		}
		if (!IPV6.matcher(ip).matches()) {
			return null;
		}
		try {
			// Con dos puntos es siempre un literal: no pregunta al DNS
			InetAddress.getByName(ip);
			return ip;
		}
		catch (UnknownHostException ex) {
			return null;
		}
	}

	public static ClientInfo unknown() {
		return new ClientInfo(null, null, null);
	}

}
