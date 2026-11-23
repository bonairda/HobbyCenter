package com.hobbycenter.identity.web;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.hobbycenter.entitlements.EntitlementService.EffectiveEntitlements;
import com.hobbycenter.identity.application.AccountService.Account;
import com.hobbycenter.identity.application.SocialService;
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
			@Schema(requiredMode = REQUIRED) EffectiveEntitlements entitlements,
			@Schema(requiredMode = REQUIRED) boolean hasPassword) {

		static MeView of(Account a, EffectiveEntitlements entitlements) {
			User u = a.user();
			return new MeView(u.getId(), u.getEmail(), u.getUsername(), u.getStatus(), u.getCreatedAt(),
					ProfileView.of(a.profile()), SettingsView.of(a.settings()), u.roleCodes(), u.permissionCodes(),
					entitlements, u.getPasswordHash() != null);
		}

	}

	record UpdateProfileRequest(@NotBlank @Size(max = 60) String displayName, @Size(max = 500) String bio,
			@Size(max = 100) String location, @NotNull ProfileVisibility visibility) {
	}

	record UpdateSettingsRequest(@NotNull @Pattern(regexp = LANG_PATTERN) String language, @NotNull ThemeMode theme,
			@NotBlank @Size(max = 50) String timezone, @NotNull @Valid PrivacyView privacy) {
	}

	/** @param currentPassword obligatoria si la cuenta ya tiene contraseña */
	record ChangePasswordRequest(String currentPassword,
			@NotBlank @Size(min = 10, max = 128) String newPassword) {
	}

	/** @param password obligatoria si la cuenta tiene contraseña */
	record DeleteAccountRequest(String password) {
	}

	/**
	 * Perfil público. Si el visitante no puede verlo (privado, solo amigos o bloqueo)
	 * {@code restricted} es true y solo se devuelven el nombre y la relación.
	 * @param supporter muestra la insignia de apoyo (feature {@code profile.supporter_badge})
	 */
	record PublicProfileView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String username, String displayName,
			UUID avatarFileId, String bio, String location, @Schema(requiredMode = REQUIRED) boolean restricted,
			Instant memberSince, Long followers, Long following, Long friends,
			@Schema(requiredMode = REQUIRED) RelationView relation, @Schema(requiredMode = REQUIRED) boolean supporter) {

		static PublicProfileView of(Account a, boolean visible, SocialService.Counts counts,
				SocialService.Relation relation, boolean supporter) {
			Profile p = a.profile();
			RelationView r = RelationView.of(relation);
			if (visible) {
				return new PublicProfileView(a.user().getId(), a.user().getUsername(), p.getDisplayName(), p.getAvatarFileId(), p.getBio(),
						p.getLocation(), false, a.user().getCreatedAt(), counts.followers(), counts.following(),
						counts.friends(), r, supporter);
			}
			return new PublicProfileView(a.user().getId(), a.user().getUsername(), p.getDisplayName(), null, null, null, true, null, null,
					null, null, r, supporter);
		}

	}

	/** Relación del visitante con el perfil; friendship: NONE, FRIENDS, OUTGOING o INCOMING. */
	record RelationView(@Schema(requiredMode = REQUIRED) boolean self, @Schema(requiredMode = REQUIRED) boolean following,
			@Schema(requiredMode = REQUIRED) boolean followedBy, @Schema(requiredMode = REQUIRED) String friendship,
			UUID friendRequestId, @Schema(requiredMode = REQUIRED) boolean blocking,
			@Schema(requiredMode = REQUIRED) boolean blockedBy) {

		static RelationView of(SocialService.Relation r) {
			return new RelationView(r.self(), r.following(), r.followedBy(), r.friendship(), r.friendRequestId(),
					r.blocking(), r.blockedBy());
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
