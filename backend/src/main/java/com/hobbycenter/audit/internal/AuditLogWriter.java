package com.hobbycenter.audit.internal;

import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.web.ClientInfo;

import tools.jackson.databind.json.JsonMapper;

/** Inserta filas en audit_logs (solo inserción). */
@Component
class AuditLogWriter {

	private final JdbcClient jdbc;

	private final JsonMapper json;

	AuditLogWriter(JdbcClient jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	void write(UUID actorId, String action, String targetType, UUID targetId, String ip, String userAgent,
			Map<String, ?> details) {
		jdbc.sql("""
				INSERT INTO audit_logs (id, actor_id, action, target_type, target_id, ip, user_agent, details)
				VALUES (:id, :actor, :action, :targetType, :targetId, CAST(:ip AS inet), :userAgent, CAST(:details AS jsonb))
				""")
			.param("id", Ids.newId())
			.param("actor", actorId)
			.param("action", action)
			.param("targetType", targetType)
			.param("targetId", targetId)
			// Un evento pendiente de antes puede traerla entre corchetes
			.param("ip", ClientInfo.cleanIp(ip))
			.param("userAgent", userAgent)
			.param("details", json.writeValueAsString(details == null ? Map.of() : details))
			.update();
	}

}
