package com.hobbycenter.identity.application;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.files.FileCatalog.FilePurpose;
import com.hobbycenter.shared.profile.AvatarFrames;
import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.entitlements.EntitlementService;
import com.hobbycenter.identity.config.IdentityProperties;
import com.hobbycenter.identity.domain.Profile;
import com.hobbycenter.identity.domain.ProfileRepository;
import com.hobbycenter.identity.domain.ProfileVisibility;
import com.hobbycenter.identity.domain.ThemeMode;
import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.domain.UserRepository;
import com.hobbycenter.identity.domain.UserSettings;
import com.hobbycenter.identity.domain.UserSettingsRepository;
import com.hobbycenter.identity.domain.UserStatus;
import com.hobbycenter.identity.events.IdentityEvents.PasswordChanged;
import com.hobbycenter.identity.events.IdentityEvents.UserAnonymized;
import com.hobbycenter.identity.events.IdentityEvents.UserDataExported;
import com.hobbycenter.identity.PersonalDataContributor;
import org.springframework.beans.factory.ObjectProvider;
import com.hobbycenter.identity.events.IdentityEvents.UserDeletionRequested;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.ClientInfo;

/** Perfil, ajustes, contraseña y derechos RGPD del usuario autenticado. */
@Service
public class AccountService {

	private static final Logger log = LoggerFactory.getLogger(AccountService.class);

	private final UserRepository users;

	private final ProfileRepository profiles;

	private final UserSettingsRepository settings;

	private final RefreshTokenService refreshTokens;

	private final PasswordEncoder passwordEncoder;

	private final EntitlementService entitlements;

	private final IdentityProperties props;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	private final SocialService social;

	private final ObjectProvider<PersonalDataContributor> contributors;

	private final FileCatalog files;

	private final AvatarFrames frames;

	AccountService(UserRepository users, ProfileRepository profiles, UserSettingsRepository settings,
			RefreshTokenService refreshTokens, PasswordEncoder passwordEncoder, EntitlementService entitlements,
			IdentityProperties props, ApplicationEventPublisher events, Clock clock, SocialService social,
			ObjectProvider<PersonalDataContributor> contributors, FileCatalog files, AvatarFrames frames) {
		this.files = files;
		this.frames = frames;
		this.social = social;
		this.contributors = contributors;
		this.users = users;
		this.profiles = profiles;
		this.settings = settings;
		this.refreshTokens = refreshTokens;
		this.passwordEncoder = passwordEncoder;
		this.entitlements = entitlements;
		this.props = props;
		this.events = events;
		this.clock = clock;
	}

	public record Account(User user, Profile profile, UserSettings settings) {
	}

	@Transactional(readOnly = true)
	public Account account(UUID userId) {
		User user = activeUser(userId);
		return new Account(user, profiles.findById(userId).orElseThrow(), settings.findById(userId).orElseThrow());
	}

	@Transactional
	public Profile updateProfile(UUID userId, String displayName, String bio, String location,
			ProfileVisibility visibility) {
		activeUser(userId);
		Profile profile = profiles.findById(userId).orElseThrow();
		profile.update(displayName, bio, location, visibility);
		return profile;
	}

	/**
	 * Foto, banner y marco (ADR-314): lo que llegue a null se quita. Las imágenes, subidas por la
	 * propia persona para eso; el marco, conseguido antes con su logro.
	 */
	@Transactional
	public Profile updateLook(UUID userId, UUID avatar, UUID banner, String frame) {
		activeUser(userId);
		Profile profile = profiles.findById(userId).orElseThrow();
		requireImage(userId, avatar, profile.getAvatarFileId(), FilePurpose.AVATAR);
		requireImage(userId, banner, profile.getBannerFileId(), FilePurpose.BANNER);
		if (frame != null && !frame.equals(profile.getAvatarFrame()) && !frames.unlocked(userId, frame)) {
			throw ApiException.conflict("frame-locked", "That frame has not been unlocked yet");
		}
		profile.updateLook(avatar, banner, frame);
		return profile;
	}

	private void requireImage(UUID userId, UUID requested, UUID current, FilePurpose purpose) {
		if (requested == null || requested.equals(current)) {
			return;
		}
		files.find(requested)
			.filter(f -> f.purpose() == purpose && f.publicFile() && userId.equals(f.ownerId()))
			.orElseThrow(() -> ApiException.badRequest("invalid-file", "The file cannot be used on the profile"));
	}

	@Transactional
	public UserSettings updateSettings(UUID userId, String language, ThemeMode theme, String timezone,
			UserSettings.Privacy privacy) {
		activeUser(userId);
		UserSettings current = settings.findById(userId).orElseThrow();
		current.update(language, theme, timezone, privacy);
		return current;
	}

	/** Guarda preferencias de la interfaz (ya validadas): apariencia e inicio. */
	@Transactional
	public UserSettings updatePreferences(UUID userId, Map<String, Object> appearance, Map<String, Object> home,
			Map<String, Object> start) {
		activeUser(userId);
		UserSettings current = settings.findById(userId).orElseThrow();
		if (appearance != null) {
			current.setPreference("appearance", appearance);
		}
		if (home != null) {
			current.setPreference("home", home);
		}
		if (start != null) {
			current.setPreference("start", start);
		}
		return current;
	}

	private static final int MAX_HOBBY_DASHBOARDS = 100;

	/** El dashboard que se ve en el inicio de un hobby (ADR-183); null = ninguno. Los demás no cambian. */
	@Transactional
	public UserSettings chooseHobbyDashboard(UUID userId, String hobby, UUID dashboardId) {
		activeUser(userId);
		UserSettings current = settings.findById(userId).orElseThrow();
		Map<String, Object> chosen = new java.util.TreeMap<>();
		if (current.getPreferences() != null && current.getPreferences().get("hobbyDashboards") instanceof Map<?, ?> m) {
			m.forEach((k, v) -> chosen.put(String.valueOf(k), v));
		}
		if (dashboardId == null) {
			chosen.remove(hobby);
		}
		else {
			chosen.put(hobby, dashboardId.toString());
			if (chosen.size() > MAX_HOBBY_DASHBOARDS) {
				throw ApiException.badRequest("validation", "hobbyDashboard: too many hobbies");
			}
		}
		current.setPreference("hobbyDashboards", chosen);
		return current;
	}

	/** Cambia la contraseña y cierra todas las sesiones; devuelve una sesión nueva. */
	@Transactional
	public RefreshTokenService.Opened changePassword(UUID userId, String currentPassword, String newPassword,
			ClientInfo client, boolean mfa) {
		User user = activeUser(userId);
		requirePassword(user, currentPassword);
		user.changePassword(passwordEncoder.encode(newPassword));
		refreshTokens.revokeAll(userId);
		events.publishEvent(new PasswordChanged(userId, false, client.ip(), client.userAgent()));
		return refreshTokens.open(userId, client, mfa);
	}

	/**
	 * Baja de la cuenta: deja de poder entrar al momento y los datos personales se
	 * anonimizan pasado el periodo de gracia ({@link #anonymizeDeletedAccounts()}).
	 */
	@Transactional
	public void deleteAccount(UUID userId, String password, ClientInfo client) {
		User user = activeUser(userId);
		requirePassword(user, password);
		user.markDeleted(clock.instant());
		refreshTokens.revokeAll(userId);
		events.publishEvent(new UserDeletionRequested(userId, client.ip(), client.userAgent()));
	}

	/** Exportación RGPD (versión mínima, síncrona): datos de cuenta, perfil, ajustes y plan. */
	@Transactional // no readOnly: registra el evento de auditoría
	public Map<String, Object> export(UUID userId, ClientInfo client) {
		Account account = account(userId);
		User u = account.user();
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("exportedAt", clock.instant());
		data.put("account", Map.of("id", u.getId(), "email", u.getEmail(), "username", u.getUsername(), "status",
				u.getStatus(), "createdAt", u.getCreatedAt(), "roles", u.roleCodes()));
		Profile p = account.profile();
		Map<String, Object> profile = new LinkedHashMap<>();
		profile.put("displayName", p.getDisplayName());
		profile.put("bio", p.getBio());
		profile.put("location", p.getLocation());
		profile.put("avatarFrame", p.getAvatarFrame());
		profile.put("visibility", p.getVisibility());
		data.put("profile", profile);
		UserSettings s = account.settings();
		data.put("settings", Map.of("language", s.getLanguage(), "theme", s.getTheme(), "timezone", s.getTimezone(),
				"privacy", s.getPrivacy()));
		data.put("entitlements", entitlements.effective(userId));
		data.put("social", social.export(userId));
		// Secciones del resto de módulos (actividad, notificaciones…)
		contributors.orderedStream().forEach(c -> data.put(c.section(), c.export(userId)));
		events.publishEvent(new UserDataExported(userId, client.ip(), client.userAgent()));
		return data;
	}

	@Transactional(readOnly = true)
	public Account publicAccount(String username) {
		User user = users.findActiveByUsername(User.normalizeUsername(username))
			.filter(u -> u.getStatus() == UserStatus.ACTIVE)
			.orElseThrow(() -> ApiException.notFound("User"));
		return new Account(user, profiles.findById(user.getId()).orElseThrow(), null);
	}

	@Scheduled(cron = "0 30 3 * * *")
	@Transactional
	public void anonymizeDeletedAccounts() {
		// Una sola instancia a la vez (ADR-054)
		ClusterLock.exclusively("identity.anonymize", java.time.Duration.ofMinutes(30), () -> {
			Instant before = clock.instant().minus(props.deletionGracePeriod());
			List<User> pending = users.findDeletedPendingAnonymization(before);
			for (User user : pending) {
				user.anonymize();
				profiles.findById(user.getId()).ifPresent(Profile::clearPersonalData);
				social.forget(user.getId());
				events.publishEvent(new UserAnonymized(user.getId()));
			}
			if (!pending.isEmpty()) {
				log.info("Anonymized {} deleted accounts", pending.size());
			}
		});
	}

	private User activeUser(UUID userId) {
		return users.findById(userId)
			.filter(User::canAuthenticate)
			.orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "unauthenticated", "Account not active"));
	}

	/**
	 * Comprueba la contraseña actual. Una cuenta sin contraseña (solo Google, ADR-046) no
	 * la tiene: basta con la sesión autenticada.
	 */
	private void requirePassword(User user, String password) {
		if (user.getPasswordHash() == null) {
			return;
		}
		if (password == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
			throw ApiException.unprocessable("wrong-password", "Current password is incorrect");
		}
	}

}
