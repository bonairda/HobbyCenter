package com.hobbycenter.identity.web;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.config.IdentityProperties;

import jakarta.servlet.http.HttpServletResponse;

/**
 * Cookie del refresh token: HttpOnly, SameSite=Strict, limitada a /api/v1/auth
 * (Documentacion/05-api-rest.md).
 */
@Component
class RefreshCookie {

	static final String NAME = "hc_refresh";

	static final String PATH = "/api/v1/auth";

	private final IdentityProperties props;

	RefreshCookie(IdentityProperties props) {
		this.props = props;
	}

	void set(HttpServletResponse response, String token) {
		response.addHeader(HttpHeaders.SET_COOKIE, base(token).maxAge(props.refreshTokenTtl()).build().toString());
	}

	void clear(HttpServletResponse response) {
		response.addHeader(HttpHeaders.SET_COOKIE, base("").maxAge(0).build().toString());
	}

	private ResponseCookie.ResponseCookieBuilder base(String value) {
		return ResponseCookie.from(NAME, value)
			.httpOnly(true)
			.secure(props.cookieSecure())
			.sameSite("Strict")
			.path(PATH);
	}

}
