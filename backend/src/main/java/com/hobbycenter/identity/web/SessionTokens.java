package com.hobbycenter.identity.web;

import java.time.Duration;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.hobbycenter.identity.application.AccessTokenService;
import com.hobbycenter.identity.application.AccessTokenService.AccessToken;
import com.hobbycenter.identity.application.AuthService;
import com.hobbycenter.identity.application.AuthService.Session;
import com.hobbycenter.identity.application.MfaService;
import com.hobbycenter.identity.config.IdentityProperties;
import com.hobbycenter.identity.web.IdentityDtos.TokenResponse;
import com.hobbycenter.shared.web.ClientInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Entrega de una sesión al navegador: cookie de refresh y access token con la sesión ({@code sid})
 * y si pasó el segundo paso. También la cookie del dispositivo ({@code hc_device}, 2 años), que
 * permite avisar de los inicios de sesión desde un dispositivo nuevo (ADR-093).
 */
@Component
class SessionTokens {

	private final AuthService auth;

	private final AccessTokenService accessTokens;

	private final MfaService mfa;

	private final RefreshCookie cookie;

	private final IdentityProperties props;

	SessionTokens(AuthService auth, AccessTokenService accessTokens, MfaService mfa, RefreshCookie cookie,
			IdentityProperties props) {
		this.auth = auth;
		this.accessTokens = accessTokens;
		this.mfa = mfa;
		this.cookie = cookie;
		this.props = props;
	}

	TokenResponse issue(Session session, HttpServletResponse response) {
		cookie.set(response, session.refreshToken());
		AccessToken token = accessTokens.issue(auth.currentUser(session.userId()), session.familyId(), session.mfa(),
				mfa.enabled(session.userId()));
		return new TokenResponse(token.value(), "Bearer", token.expiresInSeconds());
	}

	/** Datos de la petición con su dispositivo; si no tenía cookie de dispositivo, se le da una. */
	ClientInfo client(HttpServletRequest request, HttpServletResponse response) {
		ClientInfo client = ClientInfo.from(request);
		if (client.deviceId() != null) {
			return client;
		}
		String device = UUID.randomUUID().toString();
		response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(ClientInfo.DEVICE_COOKIE, device)
			.httpOnly(true)
			.secure(props.cookieSecure())
			.sameSite("Lax")
			.path("/")
			.maxAge(Duration.ofDays(730))
			.build()
			.toString());
		return new ClientInfo(client.ip(), client.userAgent(), device);
	}

}
