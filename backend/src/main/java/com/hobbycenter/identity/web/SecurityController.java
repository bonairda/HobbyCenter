package com.hobbycenter.identity.web;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
import com.hobbycenter.identity.application.MfaService;
import com.hobbycenter.identity.application.RefreshTokenService;
import com.hobbycenter.identity.application.TrustedDevices;
import com.hobbycenter.identity.application.SecurityHistory;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;
import com.hobbycenter.shared.web.PageResponse;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/**
 * Ajustes → Seguridad (ADR-093): verificación en dos pasos, sesiones abiertas e historial. Y, para
 * el equipo, el estado de seguridad de una persona y quitarle la verificación si la perdió.
 */
@RestController
@RequestMapping("/api/v1")
class SecurityController {

	private final MfaService mfa;

	private final AccountSecurityService security;

	private final SecurityHistory history;

	private final RefreshTokenService refreshTokens;

	private final TrustedDevices trusted;

	SecurityController(TrustedDevices trusted, MfaService mfa, AccountSecurityService security, SecurityHistory history,
			RefreshTokenService refreshTokens) {
		this.trusted = trusted;
		this.mfa = mfa;
		this.security = security;
		this.history = history;
		this.refreshTokens = refreshTokens;
	}

	/**
	 * @param required la verificación es obligatoria por su papel (equipo o tienda)
	 * @param sessionVerified la sesión actual pasó el segundo paso
	 */
	record MfaStatusView(@Schema(requiredMode = REQUIRED) boolean enabled, Instant enabledAt,
			@Schema(requiredMode = REQUIRED) int recoveryCodesLeft, @Schema(requiredMode = REQUIRED) boolean required,
			@Schema(requiredMode = REQUIRED) boolean sessionVerified) {
	}

	record MfaSetupView(@Schema(requiredMode = REQUIRED) String secret,
			@Schema(requiredMode = REQUIRED) String otpauthUri) {
	}

	record MfaCodeRequest(@NotBlank String code) {
	}

	record MfaDisableRequest(String password, @NotBlank String code) {
	}

	record RecoveryCodesView(@Schema(requiredMode = REQUIRED) List<String> codes) {
	}

	record OpenSessionView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) Instant startedAt,
			@Schema(requiredMode = REQUIRED) Instant lastUsedAt, String device, String ip,
			@Schema(requiredMode = REQUIRED) boolean verified, @Schema(requiredMode = REQUIRED) boolean current) {
	}

	record TrustedDeviceView(@Schema(requiredMode = REQUIRED) UUID id, String device,
			@Schema(requiredMode = REQUIRED) Instant until) {
	}

	record ClosedSessionsView(@Schema(requiredMode = REQUIRED) int closed) {
	}

	record SecurityEventView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String type,
			String ip, String device, @Schema(requiredMode = REQUIRED) Map<String, Object> detail,
			@Schema(requiredMode = REQUIRED) Instant createdAt) {
	}

	record AdminUserSecurityView(@Schema(requiredMode = REQUIRED) boolean mfaEnabled,
			@Schema(requiredMode = REQUIRED) boolean mfaRequired,
			@Schema(requiredMode = REQUIRED) List<SecurityEventView> recent) {
	}

	// --- Verificación en dos pasos ----------------------------------------------------------

	@GetMapping("/me/security/mfa")
	MfaStatusView getMyMfa() {
		MfaService.Status s = mfa.status(CurrentUser.id());
		return new MfaStatusView(s.enabled(), s.enabledAt(), s.recoveryCodesLeft(), s.required(),
				CurrentUser.mfaPassed());
	}

	@PostMapping("/me/security/mfa/setup")
	MfaSetupView startMfaSetup() {
		MfaService.Setup s = mfa.setup(CurrentUser.id());
		return new MfaSetupView(s.secret(), s.otpauthUri());
	}

	/**
	 * Confirma la activación con un código de la app. La sesión actual pasa a contar como verificada
	 * (al renovar el access token). Los códigos de recuperación solo se ven esta vez.
	 */
	@PostMapping("/me/security/mfa/confirm")
	RecoveryCodesView confirmMfaSetup(@Valid @RequestBody MfaCodeRequest r) {
		UUID userId = CurrentUser.id();
		List<String> codes = mfa.confirm(userId, r.code());
		CurrentUser.sessionId().ifPresent(sid -> refreshTokens.markMfa(userId, sid));
		return new RecoveryCodesView(codes);
	}

	@PostMapping("/me/security/mfa/disable")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void disableMfa(@Valid @RequestBody MfaDisableRequest r) {
		mfa.disable(CurrentUser.id(), r.password(), r.code());
	}

	@PostMapping("/me/security/mfa/recovery-codes")
	RecoveryCodesView regenerateRecoveryCodes(@Valid @RequestBody MfaCodeRequest r) {
		return new RecoveryCodesView(mfa.regenerateRecoveryCodes(CurrentUser.id(), r.code()));
	}

	/** Dispositivos que no piden el código, hasta cuándo (ADR-258). */
	@GetMapping("/me/security/trusted-devices")
	List<TrustedDeviceView> listMyTrustedDevices() {
		return trusted.list(CurrentUser.id())
			.stream()
			.map(d -> new TrustedDeviceView(d.id(), d.device(), d.until()))
			.toList();
	}

	@DeleteMapping("/me/security/trusted-devices")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void forgetMyTrustedDevices() {
		trusted.forgetAll(CurrentUser.id());
	}

	// --- Sesiones ---------------------------------------------------------------------------

	@GetMapping("/me/sessions")
	List<OpenSessionView> listMySessions() {
		return security.sessions(CurrentUser.id(), CurrentUser.sessionId().orElse(null))
			.stream()
			.map(s -> new OpenSessionView(s.id(), s.startedAt(), s.lastUsedAt(), s.device(), s.ip(), s.mfa(),
					s.current()))
			.toList();
	}

	@DeleteMapping("/me/sessions/{sessionId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void closeMySession(@PathVariable UUID sessionId) {
		if (CurrentUser.sessionId().map(sessionId::equals).orElse(false)) {
			throw ApiException.unprocessable("current-session", "Use sign out to close this session");
		}
		security.close(CurrentUser.id(), sessionId);
	}

	@DeleteMapping("/me/sessions")
	ClosedSessionsView closeMyOtherSessions() {
		return new ClosedSessionsView(security.closeOthers(CurrentUser.id(), CurrentUser.sessionId().orElse(null)));
	}

	// --- Historial --------------------------------------------------------------------------

	@GetMapping("/me/security/events")
	PageResponse<SecurityEventView> listMySecurityEvents(@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		PageResponse<SecurityHistory.Entry> p = history.list(CurrentUser.id(), page, size);
		return new PageResponse<>(p.content().stream().map(SecurityController::view).toList(), p.page(), p.size(),
				p.totalElements(), p.totalPages());
	}

	// --- Administración ---------------------------------------------------------------------

	@GetMapping("/admin/users/{id}/security")
	@PreAuthorize("hasAuthority('admin.user.read')")
	AdminUserSecurityView getUserSecurity(@PathVariable UUID id) {
		MfaService.Status s = mfa.status(id);
		return new AdminUserSecurityView(s.enabled(), s.required(),
				history.list(id, 0, 10).content().stream().map(SecurityController::view).toList());
	}

	/** Quita la verificación en dos pasos (la persona perdió el móvil y los códigos). */
	@DeleteMapping("/admin/users/{id}/mfa")
	@PreAuthorize("hasAuthority('admin.user.write')")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void resetUserMfa(@PathVariable UUID id) {
		mfa.reset(id, CurrentUser.id());
	}

	private static SecurityEventView view(SecurityHistory.Entry e) {
		return new SecurityEventView(e.id(), e.type(), e.ip(), e.userAgent() == null ? null
				: AccountSecurityService.describe(e.userAgent()), e.detail(), e.createdAt());
	}

}
