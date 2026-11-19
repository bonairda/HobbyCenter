package com.hobbycenter.identity.web;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.hobbycenter.entitlements.EntitlementService.EffectiveEntitlements;
import com.hobbycenter.identity.application.AccountService.Account;
import com.hobbycenter.identity.domain.Profile;
import com.hobbycenter.identity.domain.ProfileVisibility;
import com.hobbycenter.identity.domain.ThemeMode;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.domain.UserSettings;
import com.hobbycenter.identity.domain.UserStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Contratos HTTP de Identity. */
final class IdentityDtos {

	private IdentityDtos() {
	}

	static final String LANG_PATTERN = "es|en";

	static final String USERNAME_PATTERN = "^[A-Za-z0-9_.]{3,30}$";

	// --- Auth -------------------------------------------------------------------

	record RegisterRequest(@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Pattern(regexp = USERNAME_PATTERN) String username,
			@NotBlank @Size(min = 10, max = 128) String password, @NotNull @Pattern(regexp = LANG_PATTERN) String language,
			@AssertTrue boolean acceptTerms) {
	}

	record RegisterResponse(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String email,
			@Schema(requiredMode = REQUIRED) String username, @Schema(requiredMode = REQUIRED) UserStatus status) {
	}

	record TokenRequest(@NotBlank String token) {
	}

	record EmailRequest(@NotBlank @Email String email) {
	}

	record LoginRequest(@NotBlank String identifier, @NotBlank String password) {
	}

	record TokenResponse(@Schema(requiredMode = REQUIRED) String accessToken,
			@Schema(requiredMode = REQUIRED) String tokenType, @Schema(requiredMode = REQUIRED) long expiresIn) {
	}

	record ResetPasswordRequest(@NotBlank String token, @NotBlank @Size(min = 10, max = 128) String password) {
	}

	// --- Me ---------------------------------------------------------------------

	record ProfileView(@Schema(requiredMode = REQUIRED) String displayName, String bio, String location,
			@Schema(requiredMode = REQUIRED) ProfileVisibility visibility, UUID avatarFileId) {

		static ProfileView of(Profile p) {
			return new ProfileView(p.getDisplayName(), p.getBio(), p.getLocation(), p.getVisibility(),
					p.getAvatarFileId());
		}

	}

	record PrivacyView(@Schema(requiredMode = REQUIRED) boolean showCollection,
			@Schema(requiredMode = REQUIRED) boolean showWishlist, @Schema(requiredMode = REQUIRED) boolean showLists,
			@Schema(requiredMode = REQUIRED) boolean showActivity) {

		static PrivacyView of(UserSettings.Privacy p) {
			return new PrivacyView(p.showCollection(), p.showWishlist(), p.showLists(), p.showActivity());
		}

		UserSettings.Privacy toDomain() {
			return new UserSettings.Privacy(showCollection, showWishlist, showLists, showActivity);
		}

	}

	record SettingsView(@Schema(requiredMode = REQUIRED) String language,
			@Schema(requiredMode = REQUIRED) ThemeMode theme, @Schema(requiredMode = REQUIRED) String timezone,
			@Schema(requiredMode = REQUIRED) PrivacyView privacy) {

		static SettingsView of(UserSettings s) {
			return new SettingsView(s.getLanguage(), s.getTheme(), s.getTimezone(), PrivacyView.of(s.getPrivacy()));
		}

	}

	record MeView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String email,
			@Schema(requiredMode = REQUIRED) String username, @Schema(requiredMode = REQUIRED) UserStatus status,
			@Schema(requiredMode = REQUIRED) Instant createdAt, @Schema(requiredMode = REQUIRED) ProfileView profile,
			@Schema(requiredMode = REQUIRED) SettingsView settings, @Schema(requiredMode = REQUIRED) Set<String> roles,
			@Schema(requiredMode = REQUIRED) Set<String> permissions,
			@Schema(requiredMode = REQUIRED) EffectiveEntitlements entitlements) {

		static MeView of(Account a, EffectiveEntitlements entitlements) {
			User u = a.user();
			return new MeView(u.getId(), u.getEmail(), u.getUsername(), u.getStatus(), u.getCreatedAt(),
					ProfileView.of(a.profile()), SettingsView.of(a.settings()), u.roleCodes(), u.permissionCodes(),
					entitlements);
		}

	}

	record UpdateProfileRequest(@NotBlank @Size(max = 60) String displayName, @Size(max = 500) String bio,
			@Size(max = 100) String location, @NotNull ProfileVisibility visibility) {
	}

	record UpdateSettingsRequest(@NotNull @Pattern(regexp = LANG_PATTERN) String language, @NotNull ThemeMode theme,
			@NotBlank @Size(max = 50) String timezone, @NotNull @Valid PrivacyView privacy) {
	}

	record ChangePasswordRequest(@NotBlank String currentPassword,
			@NotBlank @Size(min = 10, max = 128) String newPassword) {
	}

	record DeleteAccountRequest(@NotBlank String password) {
	}

	record PublicProfileView(@Schema(requiredMode = REQUIRED) String username, String displayName, String bio,
			String location, @Schema(requiredMode = REQUIRED) boolean restricted, Instant memberSince) {

		static PublicProfileView of(Account a) {
			Profile p = a.profile();
			if (p.getVisibility() == ProfileVisibility.PUBLIC) {
				return new PublicProfileView(a.user().getUsername(), p.getDisplayName(), p.getBio(), p.getLocation(),
						false, a.user().getCreatedAt());
			}
			// FRIENDS se trata como privado hasta que exista Social (Fase 8).
			return new PublicProfileView(a.user().getUsername(), p.getDisplayName(), null, null, true, null);
		}

	}

	// --- Admin ------------------------------------------------------------------

	record AdminUserView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String email,
			@Schema(requiredMode = REQUIRED) String username, @Schema(requiredMode = REQUIRED) UserStatus status,
			@Schema(requiredMode = REQUIRED) Set<String> roles, Instant emailVerifiedAt,
			@Schema(requiredMode = REQUIRED) Instant createdAt, Instant lastLoginAt) {

		static AdminUserView of(User u) {
			return new AdminUserView(u.getId(), u.getEmail(), u.getUsername(), u.getStatus(), u.roleCodes(),
					u.getEmailVerifiedAt(), u.getCreatedAt(), u.getLastLoginAt());
		}

	}

	record AdminUpdateUserRequest(UserStatus status, Set<String> roles) {
	}

	record RoleView(@Schema(requiredMode = REQUIRED) String code,
			@Schema(requiredMode = REQUIRED) Set<String> permissions) {
	}

}
