package com.hobbycenter.shared.admin;

import java.util.Map;
import java.util.UUID;

/**
 * Una acción de administración que debe quedar en la auditoría (ADR-091): la publica el módulo
 * que la hace y la escribe Audit. Para acciones sin evento de dominio propio.
 *
 * @param action código de la acción (p. ej. {@code admin.broadcast.scheduled})
 */
public record AdminActionRecorded(UUID actorId, String action, String targetType, UUID targetId,
		Map<String, Object> details) {
}
