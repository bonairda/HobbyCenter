package com.hobbycenter.identity.application;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.audience.AudienceSegments;

/** Todas las cuentas, cuentas nuevas, con y sin actividad, e idioma (ADR-091). */
@Component
class IdentityAudienceSegments implements AudienceSegments {

	private final JdbcClient jdbc;

	IdentityAudienceSegments(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<SegmentInfo> segments() {
		return List.of(
				new SegmentInfo("ALL", null, 10),
				new SegmentInfo("NEW_ACCOUNTS", null, 20),
				new SegmentInfo("ACTIVE", "DAYS", 25),
				new SegmentInfo("INACTIVE", null, 30),
				new SegmentInfo("LANGUAGE", "LANGUAGE", 40));
	}

	@Override
	public Optional<Set<UUID>> members(String key, String param) {
		return where(key, param).map(w -> new HashSet<>(query(w).query(UUID.class).list()));
	}

	/** Solo a quien pregunta: se mira al abrir la app (ADR-323). */
	@Override
	public Optional<Boolean> contains(String key, String param, UUID userId) {
		return where(key, param)
			.map(w -> query(w + " AND u.id = :id").param("id", userId).query(UUID.class).optional().isPresent());
	}

	/** Usar la app renueva la sesión: quien la abre sin volver a entrar también cuenta como activo. */
	private static final String USED = "EXISTS (SELECT 1 FROM refresh_tokens r WHERE r.user_id = u.id AND r.created_at > now() - ";

	private static Optional<String> where(String key, String param) {
		return Optional.ofNullable(switch (key) {
			case "ALL" -> "";
			case "NEW_ACCOUNTS" -> " AND u.created_at > now() - interval '30 days'";
			case "ACTIVE" -> " AND " + USED + "make_interval(days => " + days(param) + "))";
			case "INACTIVE" -> " AND coalesce(u.last_login_at, u.created_at) < now() - interval '30 days' AND NOT " + USED
					+ "interval '30 days')";
			case "LANGUAGE" -> " AND EXISTS (SELECT 1 FROM user_settings s WHERE s.user_id = u.id AND s.language = '"
					+ ("en".equals(param) ? "en" : "es") + "')";
			default -> null;
		});
	}

	private static int days(String param) {
		return "7".equals(param) ? 7 : "90".equals(param) ? 90 : 30;
	}

	private JdbcClient.StatementSpec query(String where) {
		return jdbc.sql("SELECT u.id FROM users u WHERE u.status = 'ACTIVE' AND u.deleted_at IS NULL" + where);
	}

}
