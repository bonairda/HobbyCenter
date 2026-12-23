package com.hobbycenter.system;

/** Avisos sobre el estado de la instalación, para quien la administra. */
public final class SystemEvents {

	private SystemEvents() {
	}

	/** Hace más de un día que no se completa una copia de seguridad (ADR-252). */
	public record BackupLate(String kind) {
	}

}
