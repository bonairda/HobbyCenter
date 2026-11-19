package com.hobbycenter.identity.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.identity.application.AccessTokenService;
import com.hobbycenter.identity.application.AccessTokenService.AccessToken;
import com.hobbycenter.identity.application.AuthService;
import com.hobbycenter.identity.application.RefreshTokenService;
import com.hobbycenter.identity.application.AuthService.Session;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.web.IdentityDtos.EmailRequest;
import com.hobbycenter.identity.web.IdentityDtos.LoginRequest;
import com.hobbycenter.identity.web.IdentityDtos.RegisterRequest;
import com.hobbycenter.identity.web.IdentityDtos.RegisterResponse;
import com.hobbycenter.identity.web.IdentityDtos.ResetPasswordRequest;
import com.hobbycenter.identity.web.IdentityDtos.TokenRequest;
import com.hobbycenter.identity.web.IdentityDtos.TokenResponse;
import com.hobbycenter.shared.web.ClientInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

	private final AuthService auth;

	private final AccessTokenService accessTokens;

	private final RefreshCookie cookie;

	AuthController(AuthService auth, AccessTokenService accessTokens, RefreshCookie cookie) {
		this.auth = auth;
		this.accessTokens = accessTokens;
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
		Session session = auth.login(request.identifier(), request.password(), ClientInfo.from(http));
		return issue(session, response);
	}

	@PostMapping("/refresh")
	TokenResponse refresh(@CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken,
			HttpServletRequest http, HttpServletResponse response) {
		if (refreshToken == null || refreshToken.isBlank()) {
			throw RefreshTokenService.invalid();
		}
		try {
			return issue(auth.refresh(refreshToken, ClientInfo.from(http)), response);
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

	private TokenResponse issue(Session session, HttpServletResponse response) {
		cookie.set(response, session.refreshToken());
		AccessToken token = accessTokens.issue(auth.currentUser(session.userId()));
		return new TokenResponse(token.value(), "Bearer", token.expiresInSeconds());
	}

}
