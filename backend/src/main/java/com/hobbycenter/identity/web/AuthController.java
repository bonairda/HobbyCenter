package com.hobbycenter.identity.web;

import java.time.Duration;
import java.util.Locale;

import com.hobbycenter.shared.cluster.RateLimiter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.identity.application.AuthService;
import com.hobbycenter.identity.application.RefreshTokenService;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.application.AuthService.Session;
import com.hobbycenter.identity.web.IdentityDtos.EmailRequest;
import com.hobbycenter.identity.web.IdentityDtos.LoginRequest;
import com.hobbycenter.identity.web.IdentityDtos.MfaLoginRequest;
import com.hobbycenter.identity.web.IdentityDtos.RegisterRequest;
import com.hobbycenter.identity.web.IdentityDtos.RegisterResponse;
import com.hobbycenter.identity.web.IdentityDtos.ResetPasswordRequest;
import com.hobbycenter.identity.web.IdentityDtos.TokenRequest;
import com.hobbycenter.identity.web.IdentityDtos.TokenResponse;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.ClientInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

	private final AuthService auth;

	private final SessionTokens sessions;

	private final RefreshCookie cookie;

	private final RateLimiter limiter;

	/** Contraseñas falladas de una cuenta, vengan de donde vengan: el tope por IP no para a muchas a la vez (ADR-207). */
	private static final int FAILURES = 20;

	private static final Duration FAILURES_WINDOW = Duration.ofMinutes(15);

	AuthController(AuthService auth, SessionTokens sessions, RefreshCookie cookie, RateLimiter limiter) {
		this.limiter = limiter;
		this.auth = auth;
		this.sessions = sessions;
		this.cookie = cookie;
	}

	@PostMapping("/register")
	@ResponseStatus(HttpStatus.CREATED)
	RegisterResponse register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
		User user = auth.register(request.email(), request.username(), request.password(), request.language(),
				ClientInfo.from(http));
		return new RegisterResponse(user.getId(), user.getEmail(), user.getUsername(), user.getStatus());
	}

	@PostMapping("/verify-email")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void verifyEmail(@Valid @RequestBody TokenRequest request) {
		auth.verifyEmail(request.token());
	}

	@PostMapping("/verify-email/resend")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void resendVerification(@Valid @RequestBody EmailRequest request) {
		auth.resendVerification(request.email());
	}

	@PostMapping("/login")
	TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http,
			HttpServletResponse response) {
		String key = "login|" + request.identifier().trim().toLowerCase(Locale.ROOT);
		if (limiter.exhausted(key, FAILURES, FAILURES_WINDOW)) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "login-locked",
					"Too many failed attempts on this account, try again later");
		}
		AuthService.LoginResult result;
		try {
			result = auth.login(request.identifier(), request.password(), sessions.client(http, response));
		}
		catch (ApiException ex) {
			if (ex.status() == HttpStatus.UNAUTHORIZED) {
				limiter.tryAcquire(key, FAILURES, FAILURES_WINDOW);
			}
			throw ex;
		}
		if (result.mfaToken() != null) {
			throw mfaStep(result.mfaToken());
		}
		return sessions.issue(result.session(), response);
	}

	/**
	 * Segundo paso del inicio de sesión (ADR-093): el {@code mfaToken} del 401 {@code mfa-step} y un
	 * código de la app o de recuperación.
	 */
	@PostMapping("/login/mfa")
	TokenResponse completeMfaLogin(@Valid @RequestBody MfaLoginRequest request, HttpServletRequest http,
			HttpServletResponse response) {
		Session session = auth.passMfa(request.mfaToken(), request.code(), sessions.client(http, response));
		return sessions.issue(session, response);
	}

	/** 401 que pide el segundo paso; {@code mfaToken} vale 5 minutos. */
	static ApiException mfaStep(String mfaToken) {
		return new ApiException(HttpStatus.UNAUTHORIZED, "mfa-step", "Enter the code from your authenticator app",
				java.util.Map.of("mfaToken", mfaToken));
	}

	@PostMapping("/refresh")
	TokenResponse refresh(@CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken,
			HttpServletRequest http, HttpServletResponse response) {
		if (refreshToken == null || refreshToken.isBlank()) {
			throw RefreshTokenService.invalid();
		}
		try {
			return sessions.issue(auth.refresh(refreshToken, ClientInfo.from(http)), response);
		}
		catch (RuntimeException ex) {
			cookie.clear(response);
			throw ex;
		}
	}

	@PostMapping("/logout")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void logout(@CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken,
			HttpServletResponse response) {
		auth.logout(refreshToken);
		cookie.clear(response);
	}

	@PostMapping("/password/forgot")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void forgotPassword(@Valid @RequestBody EmailRequest request) {
		auth.forgotPassword(request.email());
	}

	@PostMapping("/password/reset")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void resetPassword(@Valid @RequestBody ResetPasswordRequest request, HttpServletRequest http) {
		auth.resetPassword(request.token(), request.password(), ClientInfo.from(http));
	}

}
