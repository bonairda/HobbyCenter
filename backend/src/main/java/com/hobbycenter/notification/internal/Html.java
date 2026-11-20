package com.hobbycenter.notification.internal;

import org.springframework.web.util.HtmlUtils;

/** Escapado HTML que conserva los caracteres no ASCII (tildes, eñes) tal cual. */
final class Html {

	private Html() {
	}

	static String escape(String text) {
		return text == null ? "" : HtmlUtils.htmlEscape(text, "UTF-8");
	}

}
