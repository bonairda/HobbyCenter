package com.hobbycenter.identity.application;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.identity.domain.User;
import com.hobbycenter.identity.domain.UserRepository;
import com.hobbycenter.identity.events.IdentityEvents.LoginFailed;
import com.hobbycenter.identity.events.IdentityEvents.MfaDisabled;
import com.hobbycenter.identity.events.IdentityEvents.MfaEnabled;
import com.hobbycenter.identity.events.IdentityEvents.MfaRecoveryCodeUsed;
import com.hobbycenter.identity.events.IdentityEvents.NewDeviceSignIn;
import com.hobbycenter.identity.events.IdentityEvents.PasswordChanged;
import com.hobbycenter.identity.events.IdentityEvents.UserImpersonated;
import com.hobbycenter.identity.events.IdentityEvents.UserLoggedIn;
import com.hobbycenter.identity.events.IdentityEvents.UserSessionsRevoked;
import com.hobbycenter.shared.web.PageResponse;

import tools.jackson.databind.json.JsonMapper;

/**
 * Historial de seguridad de cada persona (Ajustes → Seguridad, ADR-093): inicios de sesión
 * correctos y fallidos, cambios de contraseña, la verificación en dos pasos, sesiones cerradas por
 * el equipo y las veces que el equipo vio la cuenta. Se guarda un año.
 */
@Service
public class SecurityHistory {

	public enum Type {

		SIGN_IN, SIGN_IN_FAILED, NEW_DEVICE, PASSWORD_CHANGED, PASSWORD_RESET, MFA_ENABLED, MFA_DISABLED,
		MFA_RESET_BY_STAFF, RECOVERY_CODE_USED, DEVICE_TRUSTED, SESSIONS_CLOSED_BY_STAFF, VIEWED_BY_STAFF, IMPERSONATED_BY_STAFF

	}

	public record Entry(UUID id, String type, String ip, String userAgent, Map<String, Object> detail,
			Instant createdAt) {
	}

	/** Una ficha abierta varias veces seguidas por el equipo cuenta una vez cada hora. */
	static final Duration VIEW_DEDUP = Duration.ofHours(1);

	private final JdbcClient jdbc;

	private final UserRepository users;

	private final JsonMapper json;

	private final Clock clock;

	SecurityHistory(JdbcClient jdbc, UserRepository users, JsonMapper json, Clock clock) {
		this.jdbc = jdbc;
		this.users = users;
		this.json = json;
		this.clock = clock;
	}

	@Transactional
	public void record(UUID userId, Type type, String ip, String userAgent, Map<String, Object> detail) {
		jdbc.sql("""
				INSERT INTO security_events (id, user_id, type, ip, user_agent, detail, created_at)
				VALUES (:id, :u, :t, :ip, :ua, :d::jsonb, :now)
				""")
			.param("id", UUID.randomUUID())
			.param("u", userId)
			.param("t", type.name())
			.param("ip", ip)
			.param("ua", userAgent == null ? null : userAgent.substring(0, Math.min(500, userAgent.length())))
			.param("d", json.writeValueAsString(detail == null ? Map.of() : detail))
			.param("now", Timestamp.from(clock.instant()))
			.update();
	}

	/** El equipo abrió la ficha de la persona (como mucho una entrada por hora y persona del equipo). */
	@Transactional
	public void viewedByStaff(UUID userId, UUID actorId) {
		if (userId.equals(actorId)) {
			return;
		}
		boolean recent = jdbc.sql("""
				SELECT count(*) > 0 FROM security_events
				WHERE user_id = :u AND type = 'VIEWED_BY_STAFF' AND detail ->> 'actor' = :a AND created_at > :since
				""")
			.param("u", userId)
			.param("a", actorId.toString())
			.param("since", Timestamp.from(clock.instant().minus(VIEW_DEDUP)))
			.query(Boolean.class)
			.single();
		if (!recent) {
			record(userId, Type.VIEWED_BY_STAFF, null, null, Map.of("actor", actorId.toString()));
		}
	}

	/** Página del historial, lo más reciente primero. No dice quién del equipo fue (solo «el equipo»). */
	@Transactional(readOnly = true)
	public PageResponse<Entry> list(UUID userId, int page, int size) {
		int s = size <= 0 ? 20 : Math.min(size, 100);
		int p = Math.max(0, page);
		long total = jdbc.sql("SELECT count(*) FROM security_events WHERE user_id = :u")
			.param("u", userId)
			.query(Long.class)
			.single();
		List<Entry> rows = jdbc.sql("""
				SELECT id, type, ip, user_agent, detail::text AS detail, created_at FROM security_events
				WHERE user_id = :u ORDER BY created_at DESC, id DESC LIMIT :limit OFFSET :offset
				""")
			.param("u", userId)
			.param("limit", s)
			.param("offset", p * s)
			.query((rs, n) -> new Entry(rs.getObject("id", UUID.class), rs.getString("type"), rs.getString("ip"),
					rs.getString("user_agent"), publicDetail(rs.getString("detail")),
					rs.getTimestamp("created_at").toInstant()))
			.list();
		return new PageResponse<>(rows, p, s, total, (int) ((total + s - 1) / s));
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> publicDetail(String raw) {
		Map<String, Object> d = new java.util.HashMap<>(json.readValue(raw, Map.class));
		d.remove("actor");
		return d;
	}

	@Transactional
	public void purgeOld() {
		jdbc.sql("DELETE FROM security_events WHERE created_at < :before")
			.param("before", Timestamp.from(clock.instant().minus(Duration.ofDays(365))))
			.update();
	}

	// --- Eventos -----------------------------------------------------------------------

	@ApplicationModuleListener
	void on(UserLoggedIn e) {
		record(e.userId(), Type.SIGN_IN, e.ip(), e.userAgent(), Map.of());
	}

	/** Solo los fallos de contraseña de una cuenta que existe (no los de cuentas inexistentes). */
	@ApplicationModuleListener
	void on(LoginFailed e) {
		if (!"invalid-credentials".equals(e.reason())) {
			return;
		}
		String id = e.identifier();
		Optional<User> user = id.contains("@") ? users.findActiveByEmail(id) : users.findActiveByUsername(id);
		user.ifPresent(u -> record(u.getId(), Type.SIGN_IN_FAILED, e.ip(), e.userAgent(), Map.of()));
	}

	@ApplicationModuleListener
	void on(PasswordChanged e) {
		record(e.userId(), e.viaReset() ? Type.PASSWORD_RESET : Type.PASSWORD_CHANGED, e.ip(), e.userAgent(), Map.of());
	}

	@ApplicationModuleListener
	void on(MfaEnabled e) {
		record(e.userId(), Type.MFA_ENABLED, null, null, Map.of());
	}

	@ApplicationModuleListener
	void on(MfaDisabled e) {
		record(e.userId(), e.userId().equals(e.actorId()) ? Type.MFA_DISABLED : Type.MFA_RESET_BY_STAFF, null, null,
				Map.of("actor", String.valueOf(e.actorId())));
	}

	@ApplicationModuleListener
	void on(MfaRecoveryCodeUsed e) {
		record(e.userId(), Type.RECOVERY_CODE_USED, null, null, Map.of());
	}

	@ApplicationModuleListener
	void on(NewDeviceSignIn e) {
		record(e.userId(), Type.NEW_DEVICE, e.ip(), e.userAgent(), Map.of());
	}

	@ApplicationModuleListener
	void on(UserSessionsRevoked e) {
		if (e.actorId() != null && !e.actorId().equals(e.userId())) {
			record(e.userId(), Type.SESSIONS_CLOSED_BY_STAFF, null, null,
					Map.of("actor", e.actorId().toString(), "count", e.count()));
		}
	}

	/** Al anonimizar la cuenta se borra lo de seguridad (historial, dispositivos y verificación). */
	@ApplicationModuleListener
	void on(com.hobbycenter.identity.events.IdentityEvents.UserAnonymized e) {
		for (String table : List.of("security_events", "user_devices", "user_mfa_recovery_codes", "user_mfa",
				"mfa_challenges")) {
			jdbc.sql("DELETE FROM " + table + " WHERE user_id = :u").param("u", e.userId()).update();
		}
	}

	@ApplicationModuleListener
	void on(UserImpersonated e) {
		record(e.userId(), Type.IMPERSONATED_BY_STAFF, null, null,
				Map.of("actor", e.actorId().toString(), "reason", e.reason() == null ? "" : e.reason()));
	}

}
