package com.hobbycenter.identity.web;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.identity.application.AccessTokenService;
import com.hobbycenter.identity.application.AccountService;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.application.AuthService;
import com.hobbycenter.identity.application.RefreshTokenService;
import com.hobbycenter.identity.application.SocialService;
import com.hobbycenter.identity.web.IdentityDtos.ChangePasswordRequest;
import com.hobbycenter.identity.web.IdentityDtos.DeleteAccountRequest;
import com.hobbycenter.identity.web.IdentityDtos.MeView;
import com.hobbycenter.identity.web.IdentityDtos.ProfileLookRequest;
import com.hobbycenter.identity.web.IdentityDtos.ProfileView;
import com.hobbycenter.identity.web.IdentityDtos.PublicProfileView;
import com.hobbycenter.identity.web.IdentityDtos.SettingsView;
import com.hobbycenter.identity.web.IdentityDtos.TokenResponse;
import com.hobbycenter.identity.web.IdentityDtos.UpdateProfileRequest;
import com.hobbycenter.identity.web.IdentityDtos.UpdateSettingsRequest;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ClientInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1")
class MeController {

	private final AccountService accounts;

	private final AuthService auth;

	private final AccessTokenService accessTokens;

	private final EntitlementService entitlements;

	private final RefreshCookie cookie;

	private final UserDirectory users;

	private final SocialService social;

	private final SessionTokens sessions;

	MeController(AccountService accounts, AuthService auth, AccessTokenService accessTokens,
			EntitlementService entitlements, RefreshCookie cookie, UserDirectory users, SocialService social,
			SessionTokens sessions) {
		this.sessions = sessions;
		this.users = users;
		this.social = social;
		this.accounts = accounts;
		this.auth = auth;
		this.accessTokens = accessTokens;
		this.entitlements = entitlements;
		this.cookie = cookie;
	}

	@GetMapping("/me")
	MeView me() {
		UUID userId = CurrentUser.id();
		return MeView.of(accounts.account(userId), entitlements.effective(userId));
	}

	@PatchMapping("/me/profile")
	ProfileView updateMyProfile(@Valid @RequestBody UpdateProfileRequest request) {
		return ProfileView.of(accounts.updateProfile(CurrentUser.id(), request.displayName(), request.bio(),
				request.location(), request.visibility()));
	}

	/** Foto, banner y marco del perfil (ADR-314). */
	@PutMapping("/me/profile/look")
	ProfileView updateMyProfileLook(@Valid @RequestBody ProfileLookRequest request) {
		return ProfileView.of(accounts.updateLook(CurrentUser.id(), request.avatarFileId(), request.bannerFileId(),
				request.avatarFrame()));
	}

	@GetMapping("/me/settings")
	SettingsView mySettings() {
		return SettingsView.of(accounts.account(CurrentUser.id()).settings());
	}

	@PatchMapping("/me/settings")
	SettingsView updateMySettings(@Valid @RequestBody UpdateSettingsRequest request) {
		return SettingsView.of(accounts.updateSettings(CurrentUser.id(), request.language(), request.theme(),
				request.timezone(), request.privacy().toDomain()));
	}

	/** Apariencia, dashboard del inicio (fijo o rotando), por dónde se empieza y accesos rápidos. */
	@PutMapping("/me/preferences")
	SettingsView updateMyPreferences(@RequestBody IdentityDtos.UpdatePreferencesRequest request) {
		IdentityDtos.AppearanceView a = request.appearance();
		String invalid = a == null ? null : a.invalidField();
		if (invalid != null) {
			throw com.hobbycenter.shared.web.ApiException.badRequest("validation",
					"appearance." + invalid + ": unknown value");
		}
		IdentityDtos.HomeView h = request.home();
		if (h != null && !"PINNED".equals(h.mode()) && !"ROTATE".equals(h.mode())) {
			throw com.hobbycenter.shared.web.ApiException.badRequest("validation", "home.mode: PINNED or ROTATE");
		}
		IdentityDtos.StartView start = request.start();
		String badStart = start == null ? null : start.invalidField();
		if (badStart != null) {
			throw com.hobbycenter.shared.web.ApiException.badRequest("validation", "start." + badStart + ": invalid");
		}
		IdentityDtos.HobbyDashboardChoice d = request.hobbyDashboard();
		if (d != null) {
			if (d.hobby() == null || !d.hobby().matches("[a-z0-9-]{1,80}(:[A-Z0-9_]{1,60})?")) {
				throw com.hobbycenter.shared.web.ApiException.badRequest("validation", "hobbyDashboard.hobby: invalid");
			}
			accounts.chooseHobbyDashboard(CurrentUser.id(), d.hobby(), d.dashboardId());
		}
		return SettingsView.of(accounts.updatePreferences(CurrentUser.id(), a == null ? null : a.toMap(),
				h == null ? null : h.toMap(), start == null ? null : start.toMap()));
	}

	/** Cambia la contraseña, cierra el resto de sesiones y devuelve tokens nuevos. */
	@PutMapping("/me/password")
	TokenResponse changePassword(@Valid @RequestBody ChangePasswordRequest request, HttpServletRequest http,
			HttpServletResponse response) {
		UUID userId = CurrentUser.id();
		boolean mfa = CurrentUser.mfaPassed();
		RefreshTokenService.Opened opened = accounts.changePassword(userId, request.currentPassword(),
				request.newPassword(), ClientInfo.from(http), mfa);
		return sessions.issue(new AuthService.Session(userId, opened.token(), opened.familyId(), mfa), response);
	}

	/** Exportación RGPD (versión mínima: descarga JSON síncrona). */
	@PostMapping(value = "/me/export", produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Map<String, Object>> exportMyData(HttpServletRequest http) {
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"hobbycenter-export.json\"")
			.body(accounts.export(CurrentUser.id(), ClientInfo.from(http)));
	}

	@DeleteMapping("/me")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteAccount(@Valid @RequestBody DeleteAccountRequest request, HttpServletRequest http,
			HttpServletResponse response) {
		accounts.deleteAccount(CurrentUser.id(), request.password(), ClientInfo.from(http));
		cookie.clear(response);
	}

	@GetMapping("/users/{username}")
	PublicProfileView publicProfile(@PathVariable String username) {
		var account = accounts.publicAccount(username);
		UUID viewer = CurrentUser.idIfPresent().orElse(null);
		UUID ownerId = account.user().getId();
		boolean visible = users.byId(ownerId).map(u -> users.canViewProfile(u, viewer)).orElse(false);
		return PublicProfileView.of(account, visible, social.counts(ownerId), social.relation(ownerId, viewer),
				entitlements.has(ownerId, "profile.supporter_badge"));
	}

}
