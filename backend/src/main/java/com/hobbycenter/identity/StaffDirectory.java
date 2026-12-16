package com.hobbycenter.identity;

import java.util.Set;
import java.util.UUID;

/** Quién del equipo puede hacer algo, para avisarle de lo que tiene pendiente (ADR-122). */
public interface StaffDirectory {

	/** Cuentas activas con ese permiso por alguno de sus papeles. */
	Set<UUID> withPermission(String permission);

}
