package com.hobbycenter.identity.web;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.identity.application.AccountSecurityService;
import com.hobbycenter.identity.application.AppLoginCodes;
import com.hobbycenter.identity.application.AuthService;
import com.hobbycenter.identity.application.GoogleOAuthService;
import com.hobbycenter.identity.application.GoogleOAuthService.OAuthFlowException;
import com.hobbycenter.identity.config.IdentityProperties;
import com.hobbycenter.shared.mobile.AppReturns;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ClientInfo;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Login con Google y vinculación de cuentas (ADR-046). El inicio y la vuelta son
 * navegaciones del navegador (redirecciones), no llamadas de la API.
 */
@RestController
@RequestMapping("/api/v1")
class OAuthController {

	static final String STATE_COOKIE = "hc_oauth";

	private static final String STATE_PATH = "/api/v1/auth/oauth";

	private final GoogleOAuthService google;

	private final RefreshCookie refreshCookie;

	private final IdentityProperties props;

	private final AppLoginCodes appCodes;

	private final SessionTokens sessions;

	private final AccountSecurityService security;

	private final AuthService auth;

	private final AppReturns returns;

	OAuthController(GoogleOAuthService google, RefreshCookie refreshCookie, IdentityProperties props, AppLoginCodes appCodes,
			SessionTokens sessions, AccountSecurityService security, AuthService auth,
			AppReturns returns) {
		this.returns = returns;
		this.appCodes = appCodes;
		this.sessions = sessions;
		this.security = security;
		this.auth = auth;
		this.google = google;
		this.refreshCookie = refreshCookie;
		this.props = props;
	}

	record LinkTokenView(@Schema(requiredMode = REQUIRED) String token) {
	}

	record LinkedAccountView(@Schema(requiredMode = REQUIRED) String provider, String email,
			@Schema(requiredMode = REQUIRED) Instant createdAt, Instant lastLoginAt) {
	}

	/** Proveedores externos configurados (p.ej. {@code ["GOOGLE"]}). */
	@GetMapping("/auth/providers")
	List<String> listAuthProviders() {
		return google.enabled() ? List.of(GoogleOAuthService.PROVIDER) : List.of();
	}

	@Hidden
	@GetMapping("/auth/oauth/google/start")
	ResponseEntity<Void> startGoogleLogin(@RequestParam(required = false) String returnUrl,
			@RequestParam(required = false) String link, @RequestParam(required = false) String client) {
		GoogleOAuthService.Start start = google.start(returnUrl, link, "app".equals(client));
		return ResponseEntity.status(HttpStatus.FOUND)
			.header(HttpHeaders.LOCATION, start.authorizationUrl())
			.header(HttpHeaders.SET_COOKIE, stateCookie(start.stateCookie(), Duration.ofMinutes(10)))
			.build();
	}

	@Hidden
	@GetMapping("/auth/oauth/google/callback")
	ResponseEntity<Void> googleCallback(@RequestParam(required = false) String code,
			@RequestParam(required = false) String state, @RequestParam(required = false) String error,
			@CookieValue(name = STATE_COOKIE, required = false) String stateCookie, HttpServletRequest http,
			HttpServletResponse response) {
		String location;
		try {
			GoogleOAuthService.Outcome outcome = google.callback(code, state, error, stateCookie,
					sessions.client(http, response));
			if (outcome.mfaRequired()) {
				location = props.frontendUrl() + (outcome.app() ? "/auth/app-callback" : "/login")
						+ "?mfa=" + URLEncoder.encode(outcome.mfaToken(), StandardCharsets.UTF_8) + "&returnUrl="
						+ URLEncoder.encode(outcome.returnUrl() == null ? "/" : outcome.returnUrl(), StandardCharsets.UTF_8);
			}
			else if (outcome.linked()) {
				location = props.frontendUrl() + (outcome.app() ? "/auth/app-callback" : "/settings/account") + "?linked=google";
			}
			else if (outcome.appCode() != null) {
				// Enlace de la app (Android App Link): la app canjea el código por la sesión
				location = props.frontendUrl() + "/auth/app-callback?code="
						+ URLEncoder.encode(outcome.appCode(), StandardCharsets.UTF_8);
			}
			else {
				refreshCookie.set(response, outcome.refreshToken());
				location = props.frontendUrl() + "/auth/callback?returnUrl="
						+ URLEncoder.encode(outcome.returnUrl(), StandardCharsets.UTF_8);
			}
		}
		catch (OAuthFlowException ex) {
			// Desde la app, el error vuelve a la app (App Link), que lo muestra en su pantalla de login
			location = props.frontendUrl() + (ex.app() ? "/auth/app-callback" : ex.link() ? "/settings/account" : "/login")
					+ (!ex.app() ? "?oauthError=" : ex.link() ? "?linkError=" : "?error=") + ex.code();
		}
		String page = location.substring(props.frontendUrl().length());
		if (page.startsWith("/auth/app-callback")) {
			returns.remember(state, page);
		}
		response.addHeader(HttpHeaders.SET_COOKIE, stateCookie("", Duration.ZERO));
		return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, location).build();
	}

	record AppExchangeRequest(String code) {
	}

	record AppExchangeView(@Schema(requiredMode = REQUIRED) String returnUrl) {
	}

	/**
	 * Canje del código de un solo uso con el que vuelve a la app un inicio de sesión hecho en
	 * el navegador del sistema: deja la cookie de refresh en la app y devuelve la ruta de vuelta.
	 */
	@PostMapping("/auth/oauth/app-exchange")
	AppExchangeView exchangeAppLoginCode(@RequestBody AppExchangeRequest request, HttpServletRequest http,
			HttpServletResponse response) {
		ClientInfo client = sessions.client(http, response);
		AppLoginCodes.Exchanged session = appCodes.exchange(request.code(), client);
		refreshCookie.set(response, session.refreshToken());
		security.signedIn(auth.currentUser(session.userId()), client);
		return new AppExchangeView(session.returnUrl());
	}

	/** Token para vincular Google a la cuenta actual (se pasa a {@code start?link=}). */
	@PostMapping("/me/oauth/google/link-token")
	LinkTokenView createGoogleLinkToken() {
		return new LinkTokenView(google.linkToken(CurrentUser.id()));
	}

	@GetMapping("/me/oauth")
	List<LinkedAccountView> listMyLinkedAccounts() {
		return google.linkedAccounts(CurrentUser.id())
			.stream()
			.map(a -> new LinkedAccountView(a.provider(), a.email(), a.createdAt(), a.lastLoginAt()))
			.toList();
	}

	@DeleteMapping("/me/oauth/{provider}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unlinkMyAccount(@PathVariable String provider) {
		google.unlink(CurrentUser.id(), provider.toUpperCase(java.util.Locale.ROOT));
	}

	/** Cookie del estado: Lax para que llegue en la vuelta desde Google. */
	private String stateCookie(String value, Duration maxAge) {
		return ResponseCookie.from(STATE_COOKIE, value)
			.httpOnly(true)
			.secure(props.cookieSecure())
			.sameSite("Lax")
			.path(STATE_PATH)
			.maxAge(maxAge)
			.build()
			.toString();
	}

}
