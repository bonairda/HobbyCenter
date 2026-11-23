package com.hobbycenter.identity;

import java.util.UUID;

/**
 * Suspensión de cuentas desde moderación (reportes). Cierra sus sesiones; la cuenta se
 * reactiva en /admin/users. No se puede suspender a uno mismo ni a administradores.
 */
public interface UserModeration {

	/** @return {@code false} si la cuenta ya no estaba activa (suspendida, borrada…). */
	boolean suspend(UUID userId, UUID moderatorId);

}
