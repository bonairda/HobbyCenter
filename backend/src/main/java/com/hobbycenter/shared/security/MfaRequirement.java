package com.hobbycenter.shared.security;

import java.util.UUID;

/**
 * Un módulo dice si una persona necesita la verificación en dos pasos por lo que hace en él
 * (ADR-093): por ejemplo, Shops para quien forma parte del equipo de una tienda. Identity añade el
 * equipo de HobbyCenter (permiso {@code admin.access}).
 */
public interface MfaRequirement {

	boolean requiresMfa(UUID userId);

}
