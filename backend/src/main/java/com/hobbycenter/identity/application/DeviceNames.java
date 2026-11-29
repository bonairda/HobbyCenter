package com.hobbycenter.identity.application;

import java.util.Locale;

/** Nombre legible de un dispositivo a partir del user agent («Chrome en Windows»). */
final class DeviceNames {

	private DeviceNames() {
	}

	static String describe(String userAgent, Locale locale) {
		boolean es = !"en".equals(locale.getLanguage());
		if (userAgent == null || userAgent.isBlank()) {
			return es ? "dispositivo desconocido" : "unknown device";
		}
		String ua = userAgent;
		String browser;
		if (ua.contains("HobbyCenterApp") || ua.contains("; wv)")) {
			browser = es ? "App de HobbyCenter" : "HobbyCenter app";
		}
		else if (ua.contains("Edg/")) {
			browser = "Edge";
		}
		else if (ua.contains("OPR/")) {
			browser = "Opera";
		}
		else if (ua.contains("Firefox/")) {
			browser = "Firefox";
		}
		else if (ua.contains("Chrome/")) {
			browser = "Chrome";
		}
		else if (ua.contains("Safari/")) {
			browser = "Safari";
		}
		else {
			browser = es ? "Navegador" : "Browser";
		}
		String os;
		if (ua.contains("Android")) {
			os = "Android";
		}
		else if (ua.contains("iPhone") || ua.contains("iPad")) {
			os = "iOS";
		}
		else if (ua.contains("Windows")) {
			os = "Windows";
		}
		else if (ua.contains("Mac OS X") || ua.contains("Macintosh")) {
			os = "macOS";
		}
		else if (ua.contains("Linux")) {
			os = "Linux";
		}
		else {
			return browser;
		}
		return browser + (es ? " en " : " on ") + os;
	}

}
