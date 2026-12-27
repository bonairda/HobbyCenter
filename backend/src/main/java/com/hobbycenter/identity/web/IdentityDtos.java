package com.hobbycenter.identity.web;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

	/** @param returnUrl ruta de la app a la que llevar cuando confirme el correo y entre (ADR-315) */
	record RegisterRequest(@NotBlank @Email @Size(max = 254) String email,
			@NotBlank @Pattern(regexp = USERNAME_PATTERN) String username,
			@NotBlank @Size(min = 10, max = 128) String password, @NotNull @Pattern(regexp = LANG_PATTERN) String language,
			@AssertTrue boolean acceptTerms, @Size(max = 500) String returnUrl) {
	}

	record RegisterResponse(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String email,
			@Schema(requiredMode = REQUIRED) String username, @Schema(requiredMode = REQUIRED) UserStatus status) {
	}

	record TokenRequest(@NotBlank String token) {
	}

	/** Pedir un correo con enlace (confirmar la cuenta o cambiar la contraseña). */
	record AccountLinkRequest(@NotBlank @Email String email, @Size(max = 500) String returnUrl) {
	}

	record LoginRequest(@NotBlank String identifier, @NotBlank String password) {
	}

	record MfaLoginRequest(@NotBlank String mfaToken, @NotBlank String code, Boolean remember) {
	}

	record MfaTrustedLoginRequest(@NotBlank String mfaToken) {
	}

	record TokenResponse(@Schema(requiredMode = REQUIRED) String accessToken,
			@Schema(requiredMode = REQUIRED) String tokenType, @Schema(requiredMode = REQUIRED) long expiresIn) {
	}

	record ResetPasswordRequest(@NotBlank String token, @NotBlank @Size(min = 10, max = 128) String password) {
	}

	// --- Me ---------------------------------------------------------------------

	record ProfileView(@Schema(requiredMode = REQUIRED) String displayName, String bio, String location,
			@Schema(requiredMode = REQUIRED) ProfileVisibility visibility, UUID avatarFileId, String avatarUrl,
			UUID bannerFileId, String bannerUrl, String avatarFrame) {

		static ProfileView of(Profile p) {
			return new ProfileView(p.getDisplayName(), p.getBio(), p.getLocation(), p.getVisibility(),
					p.getAvatarFileId(), com.hobbycenter.files.FileCatalog.thumbUrl(p.getAvatarFileId()),
					p.getBannerFileId(), com.hobbycenter.files.FileCatalog.url(p.getBannerFileId()), p.getAvatarFrame());
		}

	}

	/** @param messages quién puede escribirte: EVERYONE, FOLLOWING, FRIENDS o NOBODY (sin él, todos) */
	record PrivacyView(@Schema(requiredMode = REQUIRED) boolean showCollection,
			@Schema(requiredMode = REQUIRED) boolean showWishlist, @Schema(requiredMode = REQUIRED) boolean showLists,
			@Schema(requiredMode = REQUIRED) boolean showActivity, String messages) {

		static PrivacyView of(UserSettings.Privacy p) {
			return new PrivacyView(p.showCollection(), p.showWishlist(), p.showLists(), p.showActivity(),
					p.messages());
		}

		UserSettings.Privacy toDomain() {
			return new UserSettings.Privacy(showCollection, showWishlist, showLists, showActivity, messages);
		}

	}

	record SettingsView(@Schema(requiredMode = REQUIRED) String language,
			@Schema(requiredMode = REQUIRED) ThemeMode theme, @Schema(requiredMode = REQUIRED) String timezone,
			@Schema(requiredMode = REQUIRED) PrivacyView privacy, @Schema(requiredMode = REQUIRED) AppearanceView appearance,
			@Schema(requiredMode = REQUIRED) HomeView home,
			@Schema(requiredMode = REQUIRED, description = "Dashboard que se ve en el inicio de cada hobby (slug → id)") Map<String, UUID> hobbyDashboards,
			@Schema(requiredMode = REQUIRED) StartView start) {

		static SettingsView of(UserSettings s) {
			Map<String, Object> prefs = s.getPreferences() == null ? Map.of() : s.getPreferences();
			return new SettingsView(s.getLanguage(), s.getTheme(), s.getTimezone(), PrivacyView.of(s.getPrivacy()),
					AppearanceView.of(prefs.get("appearance")), HomeView.of(prefs.get("home")),
					hobbyDashboards(prefs.get("hobbyDashboards")), StartView.of(prefs.get("start")));
		}

		private static Map<String, UUID> hobbyDashboards(Object raw) {
			Map<String, UUID> out = new java.util.TreeMap<>();
			if (raw instanceof Map<?, ?> map) {
				map.forEach((hobby, id) -> {
					try {
						out.put(hobby.toString(), UUID.fromString(String.valueOf(id)));
					}
					catch (IllegalArgumentException ex) {
						// Un valor estropeado no impide entrar: ese hobby se queda sin dashboard
					}
				});
			}
			return out;
		}

	}

	/**
	 * Apariencia elegida por el usuario (Fase 18 y ADR-098 de la Fase 25). Los valores desconocidos o
	 * ausentes toman el valor por defecto, así que una apariencia guardada antes sigue valiendo.
	 * @param accent color principal: AZURE, VIOLET, ROSE, GREEN, ORANGE, CYAN, MAGENTA, RED o YELLOW
	 * @param corners SOFT, ROUNDED o EXTRA
	 * @param density COMFORTABLE o COMPACT
	 * @param theme VIVID (por defecto), CALM (sobrio, el aspecto anterior), PASTEL, RETRO o DEEP (oscuro intenso)
	 * @param buttons ICON_TEXT (por defecto), ICON o TEXT
	 * @param fontSize SMALL, NORMAL, LARGE o XLARGE
	 * @param font DEFAULT o READABLE (tipografía más legible)
	 * @param background GRADIENT (por defecto), PLAIN o PATTERN
	 * @param listView vista por defecto de las listas: GRID, LIST o COMPACT
	 * @param cardFields datos de las tarjetas de items: RATING, PRICE, OWNED, TYPE, DATE
	 * @param contrast NORMAL o HIGH
	 * @param colorVision NONE, DEUTAN (rojo-verde) o TRITAN (azul-amarillo)
	 * @param motion SYSTEM (la preferencia del dispositivo), REDUCED o FULL
	 * @param hobbyColors color propio de cada hobby (slug, #rrggbb; hasta 50)
	 * @param cardSize tamaño de las tarjetas en las rejillas: SMALL, NORMAL o LARGE (ADR-201)
	 * @param width ancho de las pantallas en el ordenador: FULL (por defecto) o CENTERED
	 * @param hiddenBlocks bloques del inicio de los hobbies que no quiere ver
	 */
	record AppearanceView(@Schema(requiredMode = REQUIRED) String accent, @Schema(requiredMode = REQUIRED) String corners,
			@Schema(requiredMode = REQUIRED) String density, @Schema(requiredMode = REQUIRED) String theme,
			@Schema(requiredMode = REQUIRED) String buttons, @Schema(requiredMode = REQUIRED) String fontSize,
			@Schema(requiredMode = REQUIRED) String font, @Schema(requiredMode = REQUIRED) String background,
			@Schema(requiredMode = REQUIRED) String listView, @Schema(requiredMode = REQUIRED) List<String> cardFields,
			@Schema(requiredMode = REQUIRED) String contrast, @Schema(requiredMode = REQUIRED) String colorVision,
			@Schema(requiredMode = REQUIRED) String motion, @Schema(requiredMode = REQUIRED) Map<String, String> hobbyColors,
			@Schema(requiredMode = REQUIRED) String cardSize, @Schema(requiredMode = REQUIRED) String width,
			@Schema(requiredMode = REQUIRED) List<String> hiddenBlocks) {

		static final java.util.Set<String> ACCENTS = java.util.Set.of("AZURE", "VIOLET", "ROSE", "GREEN", "ORANGE",
				"CYAN", "MAGENTA", "RED", "YELLOW");

		static final java.util.Set<String> CORNERS = java.util.Set.of("SOFT", "ROUNDED", "EXTRA");

		static final java.util.Set<String> DENSITIES = java.util.Set.of("COMFORTABLE", "COMPACT");

		static final java.util.Set<String> THEMES = java.util.Set.of("VIVID", "CALM", "PASTEL", "RETRO", "DEEP");

		static final java.util.Set<String> BUTTONS = java.util.Set.of("ICON_TEXT", "ICON", "TEXT");

		static final java.util.Set<String> FONT_SIZES = java.util.Set.of("SMALL", "NORMAL", "LARGE", "XLARGE");

		static final java.util.Set<String> FONTS = java.util.Set.of("DEFAULT", "READABLE");

		static final java.util.Set<String> BACKGROUNDS = java.util.Set.of("GRADIENT", "PLAIN", "PATTERN");

		static final java.util.Set<String> LIST_VIEWS = java.util.Set.of("GRID", "LIST", "COMPACT");

		static final List<String> CARD_FIELDS = List.of("RATING", "PRICE", "OWNED", "TYPE", "DATE");

		static final java.util.Set<String> CONTRASTS = java.util.Set.of("NORMAL", "HIGH");

		static final java.util.Set<String> COLOR_VISIONS = java.util.Set.of("NONE", "DEUTAN", "TRITAN");

		static final java.util.Set<String> MOTIONS = java.util.Set.of("SYSTEM", "REDUCED", "FULL");

		static final java.util.Set<String> CARD_SIZES = java.util.Set.of("SMALL", "NORMAL", "LARGE");

		static final java.util.Set<String> WIDTHS = java.util.Set.of("FULL", "CENTERED");

		static final List<String> BLOCKS = List.of("DASHBOARD", "MINE", "CONTINUE", "QUEUE", "SETS", "POPULAR", "GENRES", "UPCOMING", "NEWEST",
				"NEWS", "COMMUNITIES", "PEOPLE", "MARKET", "RECOMMENDATIONS");

		static final java.util.regex.Pattern COLOR = java.util.regex.Pattern.compile("#[0-9a-fA-F]{6}");

		static final java.util.regex.Pattern SLUG = java.util.regex.Pattern.compile("[a-z0-9-]{1,60}");

		static AppearanceView of(Object raw) {
			Map<?, ?> m = raw instanceof Map<?, ?> map ? map : Map.of();
			return new AppearanceView(pick(m.get("accent"), ACCENTS, "AZURE"), pick(m.get("corners"), CORNERS, "ROUNDED"),
					pick(m.get("density"), DENSITIES, "COMFORTABLE"), pick(m.get("theme"), THEMES, "VIVID"),
					pick(m.get("buttons"), BUTTONS, "ICON_TEXT"), pick(m.get("fontSize"), FONT_SIZES, "NORMAL"),
					pick(m.get("font"), FONTS, "DEFAULT"), pick(m.get("background"), BACKGROUNDS, "GRADIENT"),
					pick(m.get("listView"), LIST_VIEWS, "GRID"), cardFields(m.get("cardFields")),
					pick(m.get("contrast"), CONTRASTS, "NORMAL"), pick(m.get("colorVision"), COLOR_VISIONS, "NONE"),
					pick(m.get("motion"), MOTIONS, "SYSTEM"), colors(m.get("hobbyColors")),
					pick(m.get("cardSize"), CARD_SIZES, "NORMAL"), pick(m.get("width"), WIDTHS, "FULL"),
					blocks(m.get("hiddenBlocks")));
		}

		private static String pick(Object value, java.util.Set<String> allowed, String fallback) {
			return value instanceof String v && allowed.contains(v) ? v : fallback;
		}

		private static List<String> cardFields(Object value) {
			if (!(value instanceof List<?> list)) {
				return CARD_FIELDS;
			}
			return CARD_FIELDS.stream().filter(list::contains).toList();
		}

		private static List<String> blocks(Object value) {
			return value instanceof List<?> list ? BLOCKS.stream().filter(list::contains).toList() : List.of();
		}

		private static Map<String, String> colors(Object value) {
			Map<String, String> out = new java.util.TreeMap<>();
			if (value instanceof Map<?, ?> map) {
				map.forEach((k, v) -> {
					if (k instanceof String slug && v instanceof String c && SLUG.matcher(slug).matches()
							&& COLOR.matcher(c).matches() && out.size() < 50) {
						out.put(slug, c.toLowerCase(java.util.Locale.ROOT));
					}
				});
			}
			return out;
		}

		/** Qué valor no es válido (o null si todos lo son); los ausentes valen por defecto. */
		String invalidField() {
			Map<String, Object[]> checks = new LinkedHashMap<>();
			checks.put("accent", new Object[] { accent, ACCENTS });
			checks.put("corners", new Object[] { corners, CORNERS });
			checks.put("density", new Object[] { density, DENSITIES });
			checks.put("theme", new Object[] { theme, THEMES });
			checks.put("buttons", new Object[] { buttons, BUTTONS });
			checks.put("fontSize", new Object[] { fontSize, FONT_SIZES });
			checks.put("font", new Object[] { font, FONTS });
			checks.put("background", new Object[] { background, BACKGROUNDS });
			checks.put("listView", new Object[] { listView, LIST_VIEWS });
			checks.put("contrast", new Object[] { contrast, CONTRASTS });
			checks.put("colorVision", new Object[] { colorVision, COLOR_VISIONS });
			checks.put("motion", new Object[] { motion, MOTIONS });
			checks.put("cardSize", new Object[] { cardSize, CARD_SIZES });
			checks.put("width", new Object[] { width, WIDTHS });
			for (var e : checks.entrySet()) {
				Object v = e.getValue()[0];
				if (v != null && !((java.util.Set<?>) e.getValue()[1]).contains(v)) {
					return e.getKey();
				}
			}
			if (cardFields != null && !CARD_FIELDS.containsAll(cardFields)) {
				return "cardFields";
			}
			if (hiddenBlocks != null && !BLOCKS.containsAll(hiddenBlocks)) {
				return "hiddenBlocks";
			}
			if (hobbyColors != null && (hobbyColors.size() > 50 || hobbyColors.entrySet()
				.stream()
				.anyMatch(e -> !SLUG.matcher(e.getKey()).matches() || e.getValue() == null
						|| !COLOR.matcher(e.getValue()).matches()))) {
				return "hobbyColors";
			}
			return null;
		}

		/** Para guardar: lo que falte, por defecto. */
		Map<String, Object> toMap() {
			Map<String, Object> raw = new LinkedHashMap<>();
			raw.put("accent", accent);
			raw.put("corners", corners);
			raw.put("density", density);
			raw.put("theme", theme);
			raw.put("buttons", buttons);
			raw.put("fontSize", fontSize);
			raw.put("font", font);
			raw.put("background", background);
			raw.put("listView", listView);
			raw.put("cardFields", cardFields);
			raw.put("contrast", contrast);
			raw.put("colorVision", colorVision);
			raw.put("motion", motion);
			raw.put("hobbyColors", hobbyColors);
			raw.put("cardSize", cardSize);
			raw.put("width", width);
			raw.put("hiddenBlocks", hiddenBlocks);
			AppearanceView a = of(raw);
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("accent", a.accent);
			m.put("corners", a.corners);
			m.put("density", a.density);
			m.put("theme", a.theme);
			m.put("buttons", a.buttons);
			m.put("fontSize", a.fontSize);
			m.put("font", a.font);
			m.put("background", a.background);
			m.put("listView", a.listView);
			m.put("cardFields", a.cardFields);
			m.put("contrast", a.contrast);
			m.put("colorVision", a.colorVision);
			m.put("motion", a.motion);
			m.put("hobbyColors", a.hobbyColors);
			m.put("cardSize", a.cardSize);
			m.put("width", a.width);
			m.put("hiddenBlocks", a.hiddenBlocks);
			return m;
		}

	}

	/**
	 * Qué muestra el inicio.
	 * @param mode PINNED (un dashboard fijo; sin {@code dashboardId}, el por defecto) o ROTATE
	 * (van cambiando solos cada {@code intervalSeconds})
	 */
	record HomeView(@Schema(requiredMode = REQUIRED) String mode, UUID dashboardId,
			@Schema(requiredMode = REQUIRED) int intervalSeconds) {

		static HomeView of(Object raw) {
			Map<?, ?> m = raw instanceof Map<?, ?> map ? map : Map.of();
			UUID id = null;
			if (m.get("dashboardId") instanceof String s && !s.isBlank()) {
				try {
					id = UUID.fromString(s);
				}
				catch (IllegalArgumentException ex) {
					id = null;
				}
			}
			int seconds = m.get("intervalSeconds") instanceof Number n ? n.intValue() : 30;
			return new HomeView("ROTATE".equals(m.get("mode")) ? "ROTATE" : "PINNED", id, Math.clamp(seconds, 10, 3600));
		}

		Map<String, Object> toMap() {
			Map<String, Object> out = new java.util.HashMap<>();
			out.put("mode", "ROTATE".equals(mode) ? "ROTATE" : "PINNED");
			if (dashboardId != null) {
				out.put("dashboardId", dashboardId.toString());
			}
			out.put("intervalSeconds", Math.clamp(intervalSeconds, 10, 3600));
			return out;
		}

	}

	/**
	 * Por dónde se empieza (ADR-347): qué se ve al abrir la app y los accesos rápidos de Inicio.
	 * @param open HOME (por defecto), HOBBY ({@code hobby} y, si se divide, {@code section}) o LAST, el
	 * último hobby que se usó en ese dispositivo
	 * @param shortcuts en su orden, como mucho {@value #MAX_SHORTCUTS}
	 */
	record StartView(@Schema(requiredMode = REQUIRED) String open, String hobby, String section,
			@Schema(requiredMode = REQUIRED) List<ShortcutView> shortcuts) {

		static final int MAX_SHORTCUTS = 8;

		private static final java.util.Set<String> OPEN = java.util.Set.of("HOME", "HOBBY", "LAST");

		static final java.util.regex.Pattern SECTION = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1,60}");

		static StartView of(Object raw) {
			Map<?, ?> m = raw instanceof Map<?, ?> map ? map : Map.of();
			List<ShortcutView> shortcuts = m.get("shortcuts") instanceof List<?> list
					? list.stream().map(ShortcutView::of).filter(java.util.Objects::nonNull).toList() : List.of();
			String open = m.get("open") instanceof String o && OPEN.contains(o) ? o : "HOME";
			return new StartView(open, text(m.get("hobby")), text(m.get("section")), shortcuts);
		}

		static String text(Object value) {
			return value instanceof String s && !s.isBlank() ? s : null;
		}

		/** Qué valor no es válido (o null si todos lo son). */
		String invalidField() {
			if (!OPEN.contains(String.valueOf(open))) {
				return "open";
			}
			if (hobby == null ? "HOBBY".equals(open) : !AppearanceView.SLUG.matcher(hobby).matches()) {
				return "hobby";
			}
			if (section != null && !SECTION.matcher(section).matches()) {
				return "section";
			}
			return shortcuts == null || shortcuts.size() > MAX_SHORTCUTS
					|| shortcuts.stream().anyMatch(s -> s == null || !s.valid()) ? "shortcuts" : null;
		}

		Map<String, Object> toMap() {
			Map<String, Object> out = new LinkedHashMap<>();
			out.put("open", open);
			out.put("hobby", hobby);
			out.put("section", section);
			out.put("shortcuts", shortcuts.stream().map(ShortcutView::toMap).toList());
			return out;
		}

	}

	/**
	 * Un acceso rápido. Lo que está en el menú coge de él su nombre y su icono; {@code label} e
	 * {@code icon} son para lo que no (una lista, una comunidad…).
	 * @param route dirección dentro de la web, sin parámetros
	 * @param section la del hobby, si se divide
	 */
	record ShortcutView(@Schema(requiredMode = REQUIRED) String route, String section, String label, String icon) {

		private static final java.util.regex.Pattern ROUTE = java.util.regex.Pattern
			.compile("(/[A-Za-z0-9_.~%-]{1,120}){1,8}");

		private static final java.util.regex.Pattern ICON = java.util.regex.Pattern.compile("[a-z0-9_]{1,40}");

		static ShortcutView of(Object raw) {
			return raw instanceof Map<?, ?> m && m.get("route") instanceof String route ? new ShortcutView(route,
					StartView.text(m.get("section")), StartView.text(m.get("label")), StartView.text(m.get("icon"))) : null;
		}

		boolean valid() {
			return route != null && ROUTE.matcher(route).matches()
					&& (section == null || StartView.SECTION.matcher(section).matches())
					&& (label == null || label.length() <= 80) && (icon == null || ICON.matcher(icon).matches());
		}

		Map<String, Object> toMap() {
			Map<String, Object> out = new LinkedHashMap<>();
			out.put("route", route);
			out.put("section", section);
			out.put("label", label);
			out.put("icon", icon);
			return out;
		}

	}

	/**
	 * Preferencias de la interfaz; las que no se envían no cambian.
	 * @param hobbyDashboard el dashboard del inicio de un hobby (ADR-183) o de una de sus secciones ({@code tcg:POKEMON}, ADR-245); solo cambia el de ese hobby
	 */
	record UpdatePreferencesRequest(AppearanceView appearance, HomeView home, HobbyDashboardChoice hobbyDashboard,
			StartView start) {
	}

	/** @param dashboardId null = ninguno */
	record HobbyDashboardChoice(@Schema(requiredMode = REQUIRED) String hobby, UUID dashboardId) {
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
	/** Lo que se ve arriba del perfil (ADR-314); null = quitarlo. */
	record ProfileLookRequest(UUID avatarFileId, UUID bannerFileId, @Size(max = 20) String avatarFrame) {
	}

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
			@Schema(requiredMode = REQUIRED) RelationView relation, @Schema(requiredMode = REQUIRED) boolean supporter,
			String avatarUrl, String bannerUrl, String avatarFrame) {

		static PublicProfileView of(Account a, boolean visible, SocialService.Counts counts,
				SocialService.Relation relation, boolean supporter) {
			Profile p = a.profile();
			RelationView r = RelationView.of(relation);
			if (visible) {
				return new PublicProfileView(a.user().getId(), a.user().getUsername(), p.getDisplayName(), p.getAvatarFileId(), p.getBio(),
						p.getLocation(), false, a.user().getCreatedAt(), counts.followers(), counts.following(),
						counts.friends(), r, supporter, com.hobbycenter.files.FileCatalog.thumbUrl(p.getAvatarFileId()),
						com.hobbycenter.files.FileCatalog.url(p.getBannerFileId()), p.getAvatarFrame());
			}
			return new PublicProfileView(a.user().getId(), a.user().getUsername(), p.getDisplayName(), null, null, null, true, null, null,
					null, null, r, supporter, null, null, null);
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
