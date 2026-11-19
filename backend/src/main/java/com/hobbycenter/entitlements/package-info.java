/**
 * Entitlements: qué capacidades tiene cada usuario (ADR-006). El código de negocio
 * solo consulta {@link com.hobbycenter.entitlements.EntitlementService}; nunca el plan.
 */
@ApplicationModule(displayName = "Entitlements")
package com.hobbycenter.entitlements;

import org.springframework.modulith.ApplicationModule;
