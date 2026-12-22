package com.hobbycenter.audit.internal;

import java.util.HashMap;
import java.util.Map;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.content.ContentEvents.ItemDeleted;
import com.hobbycenter.content.ContentEvents.ItemMerged;
import com.hobbycenter.content.ContentEvents.ItemPublished;
import com.hobbycenter.content.ContentEvents.ItemRejected;
import com.hobbycenter.entitlements.EntitlementGranted;
import com.hobbycenter.identity.events.IdentityEvents.LoginFailed;
import com.hobbycenter.identity.events.IdentityEvents.PasswordChanged;
import com.hobbycenter.identity.events.IdentityEvents.RefreshTokenReused;
import com.hobbycenter.identity.events.IdentityEvents.UserDataExported;
import com.hobbycenter.identity.events.IdentityEvents.UserDeletionRequested;
import com.hobbycenter.identity.events.IdentityEvents.UserEmailVerified;
import com.hobbycenter.identity.events.IdentityEvents.UserLoggedIn;
import com.hobbycenter.identity.events.IdentityEvents.UserRegistered;
import com.hobbycenter.identity.events.IdentityEvents.UserRolesChanged;
import com.hobbycenter.identity.events.IdentityEvents.UserStatusChanged;

/**
 * Traduce eventos de dominio a entradas de audit_logs. Entrega fiable vía el
 * registro de publicaciones de Spring Modulith (se reintenta tras reinicio).
 */
@Component
class AuditListeners {

	private static final String USER = "USER";

	private final AuditLogWriter writer;

	AuditListeners(AuditLogWriter writer) {
		this.writer = writer;
	}

	@ApplicationModuleListener
	void on(UserRegistered e) {
		writer.write(e.userId(), "user.registered", USER, e.userId(), e.ip(), e.userAgent(),
				Map.of("username", e.username(), "language", e.language()));
	}

	@ApplicationModuleListener
	void on(UserEmailVerified e) {
		writer.write(e.userId(), "user.email_verified", USER, e.userId(), null, null, Map.of());
	}

	@ApplicationModuleListener
	void on(UserLoggedIn e) {
		writer.write(e.userId(), "auth.login", USER, e.userId(), e.ip(), e.userAgent(), Map.of());
	}

	@ApplicationModuleListener
	void on(LoginFailed e) {
		writer.write(null, "auth.login_failed", null, null, e.ip(), e.userAgent(),
				Map.of("identifier", e.identifier(), "reason", e.reason()));
	}

	@ApplicationModuleListener
	void on(PasswordChanged e) {
		writer.write(e.userId(), e.viaReset() ? "auth.password_reset" : "auth.password_changed", USER, e.userId(),
				e.ip(), e.userAgent(), Map.of());
	}

	@ApplicationModuleListener
	void on(RefreshTokenReused e) {
		writer.write(e.userId(), "auth.refresh_token_reused", USER, e.userId(), e.ip(), e.userAgent(),
				Map.of("familyId", e.familyId()));
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.identity.events.IdentityEvents.NewDeviceSignIn e) {
		writer.write(e.userId(), "auth.new_device", USER, e.userId(), e.ip(), e.userAgent(), Map.of());
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.identity.events.IdentityEvents.MfaEnabled e) {
		writer.write(e.userId(), "auth.mfa_enabled", USER, e.userId(), null, null, Map.of());
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.identity.events.IdentityEvents.MfaDisabled e) {
		writer.write(e.actorId(), "auth.mfa_disabled", USER, e.userId(), null, null, Map.of());
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.identity.events.IdentityEvents.MfaRecoveryCodeUsed e) {
		writer.write(e.userId(), "auth.mfa_recovery_used", USER, e.userId(), null, null, Map.of());
	}

	@ApplicationModuleListener
	void on(UserStatusChanged e) {
		writer.write(e.changedBy(), "admin.user.status_changed", USER, e.userId(), null, null,
				Map.of("from", e.oldStatus(), "to", e.newStatus()));
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.identity.events.IdentityEvents.UserImpersonated e) {
		writer.write(e.actorId(), "admin.user.impersonated", USER, e.userId(), null, null,
				Map.of("reason", e.reason(), "until", e.until().toString()));
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.identity.events.IdentityEvents.ImpersonationEnded e) {
		writer.write(e.actorId(), "admin.user.impersonation_ended", USER, e.userId(), null, null, Map.of());
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.identity.events.IdentityEvents.UserSessionsRevoked e) {
		writer.write(e.actorId(), "admin.user.sessions_revoked", USER, e.userId(), null, null,
				e.familyId() == null ? Map.of("count", e.count()) : Map.of("count", e.count(), "sessionId", e.familyId()));
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.identity.events.IdentityEvents.RoleChanged e) {
		writer.write(e.actorId(), "admin.role." + e.change(), "ROLE", null, null, null, Map.of("role", e.code()));
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.shared.admin.AdminActionRecorded e) {
		writer.write(e.actorId(), e.action(), e.targetType(), e.targetId(), null, null, e.details());
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.configuration.ConfigurationEvents.SettingChanged e) {
		writer.write(e.actorId(), e.reverted() ? "config.setting_reverted" : "config.setting_changed", "SETTING", null,
				null, null, Map.of("key", e.key()));
	}

	@ApplicationModuleListener
	void on(UserRolesChanged e) {
		writer.write(e.changedBy(), "admin.user.roles_changed", USER, e.userId(), null, null,
				Map.of("from", e.oldRoles(), "to", e.newRoles()));
	}

	@ApplicationModuleListener
	void on(UserDeletionRequested e) {
		writer.write(e.userId(), "user.deletion_requested", USER, e.userId(), e.ip(), e.userAgent(), Map.of());
	}

	@ApplicationModuleListener
	void on(UserDataExported e) {
		writer.write(e.userId(), "user.data_exported", USER, e.userId(), e.ip(), e.userAgent(), Map.of());
	}

	@ApplicationModuleListener
	void on(EntitlementGranted e) {
		Map<String, Object> details = new HashMap<>();
		details.put("feature", e.featureKey());
		details.put("enabled", e.enabled());
		details.put("limit", e.limit());
		details.put("validUntil", e.validUntil());
		writer.write(e.grantedBy(), "admin.entitlement.granted", USER, e.userId(), null, null, details);
	}


	private static final String ITEM = "ITEM";

	@ApplicationModuleListener
	void on(ItemPublished e) {
		if (e.actorId() == null) {
			// Lo que publica solo una importación son miles de filas que tapan lo que hacen las personas (ADR-202)
			return;
		}
		writer.write(e.actorId(), "item.published", ITEM, e.itemId(), null, null,
				Map.of("contentTypeId", e.contentTypeId().toString()));
	}

	@ApplicationModuleListener
	void on(ItemRejected e) {
		Map<String, Object> details = new HashMap<>();
		details.put("reason", e.reason());
		writer.write(e.actorId(), "item.rejected", ITEM, e.itemId(), null, null, details);
	}

	@ApplicationModuleListener
	void on(ItemMerged e) {
		writer.write(e.actorId(), "item.merged", ITEM, e.itemId(), null, null,
				Map.of("targetItemId", e.targetItemId().toString()));
	}

	@ApplicationModuleListener
	void on(ItemDeleted e) {
		writer.write(e.actorId(), "item.deleted", ITEM, e.itemId(), null, null, Map.of());
	}

}
