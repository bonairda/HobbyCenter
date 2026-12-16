/**
 * Support: ideas, mejoras, errores e incidencias que manda la gente y su atención por el equipo
 * (ADR-122). Las ideas revisadas se ven y se votan; los errores y la ayuda son una conversación
 * privada entre la persona y quien tiene {@code support.manage}. Depende de Identity
 * ({@code UserDirectory}, {@code StaffDirectory}) y Files (capturas). API pública:
 * {@link com.hobbycenter.support.SupportEvents}.
 */
@ApplicationModule(displayName = "Support")
package com.hobbycenter.support;

import org.springframework.modulith.ApplicationModule;
