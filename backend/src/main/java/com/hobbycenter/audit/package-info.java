/**
 * Auditoría de acciones sensibles (audit_logs). Escucha eventos de otros módulos; administración
 * la consulta en /admin/audit (ADR-072). Sin API para otros módulos.
 */
@ApplicationModule(displayName = "Audit")
package com.hobbycenter.audit;

import org.springframework.modulith.ApplicationModule;
