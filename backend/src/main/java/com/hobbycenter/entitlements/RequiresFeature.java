package com.hobbycenter.entitlements;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marca un endpoint (método o controller) que requiere una feature habilitada para
 * el usuario autenticado. Si no la tiene responde 403 {@code entitlement-required}.
 * Los límites numéricos se comprueban en el servicio con
 * {@link EntitlementService#requireBelowLimit}.
 */
@Target({ ElementType.METHOD, ElementType.TYPE })
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequiresFeature {

	String value();

}
